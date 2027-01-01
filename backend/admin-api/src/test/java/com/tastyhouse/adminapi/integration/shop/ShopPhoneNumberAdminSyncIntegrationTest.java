package com.tastyhouse.adminapi.integration.shop;

import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopPhoneNumberAdminSyncIntegrationTest extends IntegrationTestSupport {

    private static final String CREATE_PATH = "/api/shops/v1";
    private static final String UPDATE_PATH = "/api/shops/v1/{id}";
    private static final String PRIMARY_PHONE_NUMBER = "02-111-1111";
    private static final String SECONDARY_PHONE_NUMBER = "02-222-2222";
    private static final String NEW_PHONE_NUMBER = "02-999-9999";
    private static final String UPDATED_NAME = "이름을 바꾼 가게";

    private long adminId;
    private long stationId;
    private long shopId;
    private String bearer;

    @BeforeEach
    void seedShop() {
        adminId = fixtures.seedAccountId();
        bearer = tokens.bearer(tokens.superAdmin(adminId));
        stationId = fixtures.insertStation("대표번호 테스트역");
        shopId = fixtures.insertShop("대표번호 동기화 테스트 가게");
        fixtures.insertPhoneNumber(shopId, PRIMARY_PHONE_NUMBER, true);
        fixtures.insertPhoneNumber(shopId, SECONDARY_PHONE_NUMBER, false);
        jdbc.update("UPDATE SHOP SET phone_number = ? WHERE id = ?", PRIMARY_PHONE_NUMBER, shopId);
    }

    @Test
    @DisplayName("P1 번호를 넣어 가게를 생성하면 목록에 대표 1건이 생기고 SHOP.phone_number와 같으며 관리자 이력 2건이 남는다")
    void createRegistersPrimaryPhoneNumber() throws Exception {
        String response = mockMvc.perform(post(CREATE_PATH)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(NEW_PHONE_NUMBER)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        long createdShopId = ((Number) JsonPath.read(response, "$.data")).longValue();

        assertPhoneNumbers(createdShopId, tuple(NEW_PHONE_NUMBER, true));
        assertThat(shopPhoneNumber(createdShopId)).isEqualTo(NEW_PHONE_NUMBER);
        assertAdminHistories(createdShopId, "PHONE_NUMBER", "REPRESENTATIVE_PHONE");
    }

    @Test
    @DisplayName("P2 목록에 없는 번호로 수정하면 목록에 추가되어 유일한 대표가 되고, 가게 저장에 덮이지 않고 SHOP.phone_number도 새 번호다")
    void updateWithNewNumberAddsPrimary() throws Exception {
        update(NEW_PHONE_NUMBER).andExpect(status().isOk());

        assertPhoneNumbers(
            shopId,
            tuple(PRIMARY_PHONE_NUMBER, false),
            tuple(SECONDARY_PHONE_NUMBER, false),
            tuple(NEW_PHONE_NUMBER, true)
        );
        assertThat(shopPhoneNumber(shopId)).isEqualTo(NEW_PHONE_NUMBER);
        assertThat(shopName()).isEqualTo(UPDATED_NAME);
        assertAdminHistories(shopId, "PHONE_NUMBER", "REPRESENTATIVE_PHONE");
    }

    @Test
    @DisplayName("P3 목록에 있는 다른 번호로 수정하면 행을 늘리지 않고 그 번호가 대표가 된다")
    void updateWithRegisteredNumberDesignatesIt() throws Exception {
        update(SECONDARY_PHONE_NUMBER).andExpect(status().isOk());

        assertPhoneNumbers(shopId, tuple(PRIMARY_PHONE_NUMBER, false), tuple(SECONDARY_PHONE_NUMBER, true));
        assertThat(shopPhoneNumber(shopId)).isEqualTo(SECONDARY_PHONE_NUMBER);
        assertAdminHistories(shopId, "REPRESENTATIVE_PHONE");
    }

    @Test
    @DisplayName("P4 번호를 비우거나 현재 대표를 그대로 보내면 다른 정보만 바뀌고 번호와 이력은 그대로다")
    void updateWithBlankOrSameNumberKeepsPhoneNumbers() throws Exception {
        for (String phoneNumber : new String[] {null, "", PRIMARY_PHONE_NUMBER}) {
            update(phoneNumber).andExpect(status().isOk());

            assertPhoneNumbers(shopId, tuple(PRIMARY_PHONE_NUMBER, true), tuple(SECONDARY_PHONE_NUMBER, false));
            assertThat(shopPhoneNumber(shopId)).isEqualTo(PRIMARY_PHONE_NUMBER);
        }
        assertThat(shopName()).isEqualTo(UPDATED_NAME);
        assertAdminHistories(shopId);
    }

    @Test
    @DisplayName("P5 번호가 10개인 가게를 새 번호로 수정하면 400 SHOP_PHONE_NUMBER_LIMIT_EXCEEDED이고 가게 이름까지 롤백된다")
    void updateOverLimitRollsBackWholeUpdate() throws Exception {
        for (int i = 0; i < 8; i++) {
            fixtures.insertPhoneNumber(shopId, "02-333-000" + i, false);
        }
        String nameBefore = shopName();

        update(NEW_PHONE_NUMBER)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("SHOP_PHONE_NUMBER_LIMIT_EXCEEDED"));

        assertThat(shopName()).isEqualTo(nameBefore);
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_PHONE_NUMBER WHERE shop_id = ?", Integer.class, shopId)).isEqualTo(10);
        assertThat(shopPhoneNumber(shopId)).isEqualTo(PRIMARY_PHONE_NUMBER);
        assertAdminHistories(shopId);
    }

    @Test
    @DisplayName("P6 번호가 하나도 없는 가게를 번호를 넣어 수정하면 그 번호가 유일한 대표이자 SHOP.phone_number가 된다")
    void updateShopWithoutPhoneNumbersAddsFirstPrimary() throws Exception {
        jdbc.update("DELETE FROM SHOP_PHONE_NUMBER WHERE shop_id = ?", shopId);

        update(NEW_PHONE_NUMBER).andExpect(status().isOk());

        assertPhoneNumbers(shopId, tuple(NEW_PHONE_NUMBER, true));
        assertThat(shopPhoneNumber(shopId)).isEqualTo(NEW_PHONE_NUMBER);
        assertAdminHistories(shopId, "PHONE_NUMBER", "REPRESENTATIVE_PHONE");
    }

    private ResultActions update(String phoneNumber) throws Exception {
        return mockMvc.perform(put(UPDATE_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body(phoneNumber)));
    }

    private String body(String phoneNumber) {
        String phoneNumberJson = phoneNumber == null ? "null" : "\"" + phoneNumber + "\"";
        return """
            {"stationId":%d,"name":"%s","latitude":37.5,"longitude":127.0,"phoneNumber":%s}
            """.formatted(stationId, UPDATED_NAME, phoneNumberJson);
    }

    private void assertPhoneNumbers(long targetShopId, Tuple... expected) {
        assertThat(jdbc.queryForList(
            "SELECT phone_number, is_primary FROM SHOP_PHONE_NUMBER WHERE shop_id = ? ORDER BY id", targetShopId))
            .extracting(row -> row.get("phone_number"), row -> row.get("is_primary"))
            .containsExactly(expected);
    }

    private void assertAdminHistories(long targetShopId, String... changeTypes) {
        List<String> recorded = jdbc.queryForList(
            "SELECT change_type FROM SHOP_CHANGE_HISTORY "
                + "WHERE shop_id = ? AND actor_type = 'ADMIN' AND actor_id = ? ORDER BY id",
            String.class, targetShopId, adminId);
        Integer total = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, targetShopId);
        assertThat(recorded).containsExactly(changeTypes);
        assertThat(total).isEqualTo(changeTypes.length);
    }

    private String shopPhoneNumber(long targetShopId) {
        return jdbc.queryForObject("SELECT phone_number FROM SHOP WHERE id = ?", String.class, targetShopId);
    }

    private String shopName() {
        return jdbc.queryForObject("SELECT name FROM SHOP WHERE id = ?", String.class, shopId);
    }
}
