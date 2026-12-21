package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopPhoneNumberAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String CREATE_PATH = "/api/shops/v1/{id}/phone-numbers";
    private static final String DELETE_PATH = "/api/shops/v1/phone-numbers/{phoneNumberId}";
    private static final String PRIMARY_PATH = "/api/shops/v1/phone-numbers/{phoneNumberId}/primary";
    private static final String NEW_PHONE_NUMBER = "02-1234-5678";
    private static final String PRIMARY_PHONE_NUMBER = "02-111-1111";
    private static final String SECONDARY_PHONE_NUMBER = "02-222-2222";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long primaryPhoneNumberId;
    private long secondaryPhoneNumberId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("phone-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("phone-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "전화번호 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "전화번호 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("I5 다른 점주가 남의 가게에 전화번호를 추가하면 403 SHOP_ACCESS_DENIED이고 번호·대표번호·이력이 모두 비어 있다")
    void otherOwnerCannotAddPhoneNumber() throws Exception {
        create(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(phoneNumbers()).isEmpty();
        assertThat(shopPhoneNumber()).isNull();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("I6 가게 점주가 첫 전화번호를 추가하면 200이고 대표로 등록되며 SHOP.phone_number와 이력 2행이 남는다")
    void ownerAddsFirstPhoneNumberAsPrimary() throws Exception {
        create(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isNumber());

        assertThat(phoneNumbers())
            .extracting(row -> row.get("phone_number"), row -> row.get("is_primary"))
            .containsExactly(tuple(NEW_PHONE_NUMBER, true));
        assertThat(shopPhoneNumber()).isEqualTo(NEW_PHONE_NUMBER);
        assertChangeHistories(
            tuple("PHONE_NUMBER", "CREATE"),
            tuple("REPRESENTATIVE_PHONE", "UPDATE")
        );
    }

    @Test
    @DisplayName("I7 다른 점주가 가게 id 없는 경로로 남의 전화번호를 삭제하면 403 SHOP_ACCESS_DENIED이고 두 번호가 남으며 이력이 없다")
    void otherOwnerCannotDeletePhoneNumber() throws Exception {
        seedTwoPhoneNumbers();

        remove(secondaryPhoneNumberId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(phoneNumberIds()).containsExactlyInAnyOrder(primaryPhoneNumberId, secondaryPhoneNumberId);
        assertThat(shopPhoneNumber()).isEqualTo(PRIMARY_PHONE_NUMBER);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("I8 가게 점주가 비대표 전화번호를 삭제하면 200이고 그 행만 지워지며 PHONE_NUMBER DELETE 이력이 1행 남는다")
    void ownerDeletesSecondaryPhoneNumber() throws Exception {
        seedTwoPhoneNumbers();

        remove(secondaryPhoneNumberId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(phoneNumberIds()).containsExactly(primaryPhoneNumberId);
        assertThat(shopPhoneNumber()).isEqualTo(PRIMARY_PHONE_NUMBER);
        assertChangeHistories(tuple("PHONE_NUMBER", "DELETE"));
    }

    @Test
    @DisplayName("I9 다른 점주가 남의 전화번호를 대표로 지정하면 403 SHOP_ACCESS_DENIED이고 대표 여부와 SHOP.phone_number가 그대로이며 이력이 없다")
    void otherOwnerCannotDesignatePrimary() throws Exception {
        seedTwoPhoneNumbers();

        designatePrimary(secondaryPhoneNumberId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(primaryFlag(primaryPhoneNumberId)).isEqualTo(1);
        assertThat(primaryFlag(secondaryPhoneNumberId)).isEqualTo(0);
        assertThat(shopPhoneNumber()).isEqualTo(PRIMARY_PHONE_NUMBER);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("I10 가게 점주가 비대표 번호를 대표로 지정하면 200이고 대표가 바뀌며 SHOP.phone_number와 REPRESENTATIVE_PHONE UPDATE 이력 1행이 남는다")
    void ownerDesignatesPrimary() throws Exception {
        seedTwoPhoneNumbers();

        designatePrimary(secondaryPhoneNumberId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(primaryFlag(primaryPhoneNumberId)).isEqualTo(0);
        assertThat(primaryFlag(secondaryPhoneNumberId)).isEqualTo(1);
        assertThat(shopPhoneNumber()).isEqualTo(SECONDARY_PHONE_NUMBER);
        assertChangeHistories(tuple("REPRESENTATIVE_PHONE", "UPDATE"));
    }

    private void seedTwoPhoneNumbers() {
        primaryPhoneNumberId = fixtures.insertPhoneNumber(shopId, PRIMARY_PHONE_NUMBER, true);
        secondaryPhoneNumberId = fixtures.insertPhoneNumber(shopId, SECONDARY_PHONE_NUMBER, false);
        jdbc.update("UPDATE SHOP SET phone_number = ? WHERE id = ?", PRIMARY_PHONE_NUMBER, shopId);
    }

    private ResultActions create(String token) throws Exception {
        return mockMvc.perform(post(CREATE_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"phoneNumber\":\"" + NEW_PHONE_NUMBER + "\",\"virtual\":false}"));
    }

    private ResultActions remove(long phoneNumberId, String token) throws Exception {
        return mockMvc.perform(delete(DELETE_PATH, phoneNumberId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions designatePrimary(long phoneNumberId, String token) throws Exception {
        return mockMvc.perform(patch(PRIMARY_PATH, phoneNumberId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private List<Map<String, Object>> phoneNumbers() {
        return jdbc.queryForList("SELECT phone_number, is_primary FROM SHOP_PHONE_NUMBER WHERE shop_id = ?", shopId);
    }

    private List<Long> phoneNumberIds() {
        return jdbc.queryForList("SELECT id FROM SHOP_PHONE_NUMBER WHERE shop_id = ?", Long.class, shopId);
    }

    private int primaryFlag(long phoneNumberId) {
        Integer flag = jdbc.queryForObject(
            "SELECT is_primary FROM SHOP_PHONE_NUMBER WHERE id = ?", Integer.class, phoneNumberId);
        return flag == null ? -1 : flag;
    }

    private String shopPhoneNumber() {
        return jdbc.queryForObject("SELECT phone_number FROM SHOP WHERE id = ?", String.class, shopId);
    }

    private void assertNoChangeHistory() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, shopId);
        assertThat(count).isZero();
    }

    private void assertChangeHistories(Tuple... expected) {
        List<Map<String, Object>> histories = jdbc.queryForList(
            "SELECT change_type, action_type, actor_type, actor_id FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", shopId);
        assertThat(histories)
            .extracting(row -> row.get("change_type"), row -> row.get("action_type"))
            .containsExactlyInAnyOrder(expected);
        assertThat(histories)
            .allSatisfy(history -> {
                assertThat(history.get("actor_type")).isEqualTo("CEO");
                assertThat(((Number) history.get("actor_id")).longValue()).isEqualTo(ownerCeoId);
            });
    }
}
