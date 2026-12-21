package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopDeliveryTipAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String TIERS_PATH = "/api/shops/v1/{id}/delivery-tips/tiers";
    private static final String DISTANCE_PATH = "/api/shops/v1/{id}/delivery-tips/distance";
    private static final String REGIONS_PATH = "/api/shops/v1/{id}/delivery-tips/regions";
    private static final String TIERS_BODY = "{\"tiers\":[{\"minOrderAmount\":0,\"tipAmount\":3000}]}";
    private static final String DISTANCE_BODY =
        "{\"baseDistanceMeters\":1000,\"surchargeUnit\":\"PER_500M\",\"surchargeAmount\":500}";
    private static final int SEEDED_TIP_AMOUNT = 2000;

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long adminDongXId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("tip-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("tip-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "배달팁 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "배달팁 인가 통합 테스트 가게 2");
        adminDongXId = fixtures.insertAdminDong("1168010100", "역삼1동");
        fixtures.insertAdminDong("1168010200", "역삼2동");
        fixtures.insertShopDeliveryArea(shopId, adminDongXId);
        fixtures.insertDeliveryTipTier(shopId, 0, 0, SEEDED_TIP_AMOUNT);
    }

    @Test
    @DisplayName("T1 다른 점주가 남의 가게 구간별 배달팁을 바꾸면 403 SHOP_ACCESS_DENIED이고 기존 구간과 이력이 그대로다")
    void otherOwnerCannotReplaceTiers() throws Exception {
        send(TIERS_PATH, tokens.ceo(otherCeoId), TIERS_BODY)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertSingleTier(0, SEEDED_TIP_AMOUNT);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("T2 가게 점주가 구간별 배달팁을 바꾸면 200이고 구간 팁이 3,000원으로 바뀌며 DELIVERY_TIP_TIER 이력이 1행 남는다")
    void ownerReplacesTiers() throws Exception {
        send(TIERS_PATH, tokens.ceo(ownerCeoId), TIERS_BODY)
            .andExpect(status().isOk());

        assertSingleTier(0, 3000);
        assertSingleChangeHistory("DELIVERY_TIP_TIER", "UPDATE");
    }

    @Test
    @DisplayName("T3 다른 점주가 남의 가게 거리별 배달팁을 설정하면 403 SHOP_ACCESS_DENIED이고 설정 행과 이력이 생기지 않는다")
    void otherOwnerCannotChangeDistanceTip() throws Exception {
        send(DISTANCE_PATH, tokens.ceo(otherCeoId), DISTANCE_BODY)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(countRows("SHOP_DELIVERY_TIP_SETTING")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("T4 가게 점주가 거리별 배달팁을 설정하면 200이고 DISTANCE 설정 1행과 DELIVERY_TIP_DISTANCE 이력 1행이 남는다")
    void ownerChangesDistanceTip() throws Exception {
        send(DISTANCE_PATH, tokens.ceo(ownerCeoId), DISTANCE_BODY)
            .andExpect(status().isOk());

        List<Map<String, Object>> settings = jdbc.queryForList(
            "SELECT extra_tip_type, base_distance_meters, surcharge_unit, surcharge_amount "
                + "FROM SHOP_DELIVERY_TIP_SETTING WHERE shop_id = ?", shopId);
        assertThat(settings).hasSize(1);
        Map<String, Object> setting = settings.get(0);
        assertThat(setting.get("extra_tip_type")).isEqualTo("DISTANCE");
        assertThat(((Number) setting.get("base_distance_meters")).intValue()).isEqualTo(1000);
        assertThat(setting.get("surcharge_unit")).isEqualTo("PER_500M");
        assertThat(((Number) setting.get("surcharge_amount")).intValue()).isEqualTo(500);
        assertSingleChangeHistory("DELIVERY_TIP_DISTANCE", "UPDATE");
    }

    @Test
    @DisplayName("T5 다른 점주가 남의 가게 지역별 배달팁을 설정하면 403 SHOP_ACCESS_DENIED이고 지역팁 행과 이력이 생기지 않는다")
    void otherOwnerCannotReplaceRegionTips() throws Exception {
        send(REGIONS_PATH, tokens.ceo(otherCeoId), regionsBody())
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(countRows("SHOP_DELIVERY_TIP_REGION")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("T6 가게 점주가 지역별 배달팁을 설정하면 200이고 행정동 X 2,000원 1행과 DELIVERY_TIP_REGION 이력 1행이 남는다")
    void ownerReplacesRegionTips() throws Exception {
        send(REGIONS_PATH, tokens.ceo(ownerCeoId), regionsBody())
            .andExpect(status().isOk());

        List<Map<String, Object>> regions = jdbc.queryForList(
            "SELECT admin_dong_id, tip_amount FROM SHOP_DELIVERY_TIP_REGION WHERE shop_id = ?", shopId);
        assertThat(regions).hasSize(1);
        assertThat(((Number) regions.get(0).get("admin_dong_id")).longValue()).isEqualTo(adminDongXId);
        assertThat(((Number) regions.get(0).get("tip_amount")).intValue()).isEqualTo(2000);
        assertSingleChangeHistory("DELIVERY_TIP_REGION", "UPDATE");
    }

    private String regionsBody() {
        return "{\"regions\":[{\"adminDongId\":" + adminDongXId + ",\"tipAmount\":2000}]}";
    }

    private ResultActions send(String path, String token, String body) throws Exception {
        return mockMvc.perform(put(path, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void assertSingleTier(int expectedMinOrderAmount, int expectedTipAmount) {
        List<Map<String, Object>> tiers = jdbc.queryForList(
            "SELECT min_order_amount, tip_amount FROM SHOP_DELIVERY_TIP_TIER WHERE shop_id = ? ORDER BY tier_order", shopId);
        assertThat(tiers).hasSize(1);
        assertThat(((Number) tiers.get(0).get("min_order_amount")).intValue()).isEqualTo(expectedMinOrderAmount);
        assertThat(((Number) tiers.get(0).get("tip_amount")).intValue()).isEqualTo(expectedTipAmount);
    }

    private int countRows(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
    }

    private void assertNoChangeHistory() {
        assertThat(countRows("SHOP_CHANGE_HISTORY")).isZero();
    }

    private void assertSingleChangeHistory(String changeType, String actionType) {
        List<Map<String, Object>> histories = jdbc.queryForList(
            "SELECT change_type, action_type, actor_type, actor_id FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", shopId);
        assertThat(histories).hasSize(1);
        Map<String, Object> history = histories.get(0);
        assertThat(history.get("change_type")).isEqualTo(changeType);
        assertThat(history.get("action_type")).isEqualTo(actionType);
        assertThat(history.get("actor_type")).isEqualTo("CEO");
        assertThat(((Number) history.get("actor_id")).longValue()).isEqualTo(ownerCeoId);
    }
}
