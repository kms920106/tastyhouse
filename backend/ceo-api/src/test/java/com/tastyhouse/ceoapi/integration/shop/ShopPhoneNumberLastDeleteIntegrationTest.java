package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopPhoneNumberLastDeleteIntegrationTest extends IntegrationTestSupport {

    private static final String DELETE_PATH = "/api/shops/v1/phone-numbers/{phoneNumberId}";
    private static final String PRIMARY_PHONE_NUMBER = "02-111-1111";
    private static final String SECONDARY_PHONE_NUMBER = "02-222-2222";

    private long shopId;
    private long primaryPhoneNumberId;
    private String bearer;

    @BeforeEach
    void seedPrimaryPhoneNumber() {
        long ceoId = fixtures.insertCeo("phone-last-delete-ceo");
        shopId = fixtures.insertShop(ceoId, "마지막 번호 삭제 테스트 가게");
        primaryPhoneNumberId = fixtures.insertPhoneNumber(shopId, PRIMARY_PHONE_NUMBER, true);
        jdbc.update("UPDATE SHOP SET phone_number = ? WHERE id = ?", PRIMARY_PHONE_NUMBER, shopId);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("L1 마지막 번호를 삭제하면 200이고 SHOP.phone_number가 NULL이 되며 대표번호 미설정 이력이 남는다")
    void deletingLastPhoneNumberClearsShopPhoneNumber() throws Exception {
        remove(primaryPhoneNumberId).andExpect(status().isOk());

        assertThat(phoneNumberCount()).isZero();
        assertThat(shopPhoneNumber()).isNull();
        assertRepresentativeHistory("대표번호: 미설정");
    }

    @Test
    @DisplayName("L2 대조: 번호가 남아 있으면 대표 삭제는 200이고 남은 번호가 대표와 SHOP.phone_number가 된다")
    void deletingPrimaryPromotesRemainingPhoneNumber() throws Exception {
        long secondaryPhoneNumberId = fixtures.insertPhoneNumber(shopId, SECONDARY_PHONE_NUMBER, false);

        remove(primaryPhoneNumberId).andExpect(status().isOk());

        assertThat(jdbc.queryForList(
            "SELECT id FROM SHOP_PHONE_NUMBER WHERE shop_id = ? AND is_primary = 1", Long.class, shopId))
            .containsExactly(secondaryPhoneNumberId);
        assertThat(shopPhoneNumber()).isEqualTo(SECONDARY_PHONE_NUMBER);
        assertRepresentativeHistory("대표번호: " + SECONDARY_PHONE_NUMBER);
    }

    private ResultActions remove(long phoneNumberId) throws Exception {
        return mockMvc.perform(delete(DELETE_PATH, phoneNumberId).header(HttpHeaders.AUTHORIZATION, bearer));
    }

    private Integer phoneNumberCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_PHONE_NUMBER WHERE shop_id = ?", Integer.class, shopId);
    }

    private String shopPhoneNumber() {
        return jdbc.queryForObject("SELECT phone_number FROM SHOP WHERE id = ?", String.class, shopId);
    }

    private void assertRepresentativeHistory(String newValue) {
        List<Map<String, Object>> histories = jdbc.queryForList(
            "SELECT previous_value, new_value FROM SHOP_CHANGE_HISTORY "
                + "WHERE shop_id = ? AND change_type = 'REPRESENTATIVE_PHONE'", shopId);
        assertThat(histories)
            .extracting(row -> row.get("previous_value"), row -> row.get("new_value"))
            .containsExactly(tuple("대표번호: " + PRIMARY_PHONE_NUMBER, newValue));
    }
}
