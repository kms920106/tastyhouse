package com.tastyhouse.ceoapi.integration.shop;

import java.time.LocalTime;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopDeliveryTipAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String TIERS_PATH = "/api/shops/v1/{id}/delivery-tips/tiers";
    private static final String DISTANCE_PATH = "/api/shops/v1/{id}/delivery-tips/distance";
    private static final String REGIONS_PATH = "/api/shops/v1/{id}/delivery-tips/regions";
    private static final String SCHEDULES_PATH = "/api/shops/v1/{id}/delivery-tips/schedules";
    private static final String HOLIDAY_PATH = "/api/shops/v1/{id}/delivery-tips/holiday";
    private static final String TIERS_BODY = "{\"tiers\":[{\"minOrderAmount\":0,\"tipAmount\":3000}]}";
    private static final String DISTANCE_BODY =
        "{\"baseDistanceMeters\":1000,\"surchargeUnit\":\"PER_500M\",\"surchargeAmount\":500}";
    private static final String SCHEDULES_BODY =
        "{\"schedules\":[{\"dayType\":\"WEEKEND\",\"startTime\":\"18:00\",\"endTime\":\"22:00\",\"tipAmount\":1000}]}";
    private static final String HOLIDAY_BODY = "{\"tipAmount\":2000}";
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

    @Test
    @DisplayName("T7 다른 점주가 남의 가게 시간별 배달팁을 바꾸면 403 SHOP_ACCESS_DENIED이고 기존 시간대 1행과 이력이 그대로다")
    void otherOwnerCannotReplaceScheduleTips() throws Exception {
        seedWeekdayLunchScheduleTip();

        send(SCHEDULES_PATH, tokens.ceo(otherCeoId), SCHEDULES_BODY)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertSingleScheduleTip("WEEKDAY", LocalTime.of(11, 0), LocalTime.of(14, 0), 500);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("T8 가게 점주가 시간별 배달팁을 바꾸면 200이고 주말 18:00~22:00 1,000원 1행으로 교체되며 DELIVERY_TIP_SCHEDULE 이력이 1행 남는다")
    void ownerReplacesScheduleTips() throws Exception {
        seedWeekdayLunchScheduleTip();

        send(SCHEDULES_PATH, tokens.ceo(ownerCeoId), SCHEDULES_BODY)
            .andExpect(status().isOk());

        assertSingleScheduleTip("WEEKEND", LocalTime.of(18, 0), LocalTime.of(22, 0), 1000);
        assertSingleChangeHistory("DELIVERY_TIP_SCHEDULE", "UPDATE");
    }

    @Test
    @DisplayName("T9 다른 점주가 남의 가게 공휴일 배달팁을 설정하면 403 SHOP_ACCESS_DENIED이고 공휴일 팁 행과 이력이 생기지 않는다")
    void otherOwnerCannotChangeHolidayTip() throws Exception {
        send(HOLIDAY_PATH, tokens.ceo(otherCeoId), HOLIDAY_BODY)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(countRows("SHOP_DELIVERY_TIP_HOLIDAY")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("T10 가게 점주가 공휴일 배달팁을 설정하면 200이고 2,000원 1행과 DELIVERY_TIP_HOLIDAY 이력 1행이 남는다")
    void ownerChangesHolidayTip() throws Exception {
        send(HOLIDAY_PATH, tokens.ceo(ownerCeoId), HOLIDAY_BODY)
            .andExpect(status().isOk());

        List<Integer> holidayTips = jdbc.queryForList(
            "SELECT tip_amount FROM SHOP_DELIVERY_TIP_HOLIDAY WHERE shop_id = ?", Integer.class, shopId);
        assertThat(holidayTips).containsExactly(2000);
        assertSingleChangeHistory("DELIVERY_TIP_HOLIDAY", "UPDATE");
    }

    @Test
    @DisplayName("T11 다른 점주가 남의 가게 거리별 배달팁을 해제하면 403 SHOP_ACCESS_DENIED이고 DISTANCE 설정 4컬럼과 이력이 그대로다")
    void otherOwnerCannotRemoveDistanceTip() throws Exception {
        fixtures.insertDeliveryTipSetting(shopId, "DISTANCE", 1000, "PER_500M", 500);

        remove(DISTANCE_PATH, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        Map<String, Object> setting = loadSingleSetting();
        assertThat(setting.get("extra_tip_type")).isEqualTo("DISTANCE");
        assertThat(((Number) setting.get("base_distance_meters")).intValue()).isEqualTo(1000);
        assertThat(setting.get("surcharge_unit")).isEqualTo("PER_500M");
        assertThat(((Number) setting.get("surcharge_amount")).intValue()).isEqualTo(500);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("T12 가게 점주가 거리별 배달팁을 해제하면 200이고 설정이 NONE과 NULL 3컬럼으로 비워지며 DELIVERY_TIP_DISTANCE DELETE 이력이 1행 남는다")
    void ownerRemovesDistanceTip() throws Exception {
        fixtures.insertDeliveryTipSetting(shopId, "DISTANCE", 1000, "PER_500M", 500);

        remove(DISTANCE_PATH, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        Map<String, Object> setting = loadSingleSetting();
        assertThat(setting.get("extra_tip_type")).isEqualTo("NONE");
        assertThat(setting.get("base_distance_meters")).isNull();
        assertThat(setting.get("surcharge_unit")).isNull();
        assertThat(setting.get("surcharge_amount")).isNull();
        assertSingleChangeHistory("DELIVERY_TIP_DISTANCE", "DELETE");
    }

    @Test
    @DisplayName("T13 다른 점주가 남의 가게 지역별 배달팁을 전체 삭제하면 403 SHOP_ACCESS_DENIED이고 지역팁 1행과 REGION 설정과 이력이 그대로다")
    void otherOwnerCannotRemoveRegionTips() throws Exception {
        seedRegionTip();

        remove(REGIONS_PATH, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(countRows("SHOP_DELIVERY_TIP_REGION")).isEqualTo(1);
        assertThat(loadSingleSetting().get("extra_tip_type")).isEqualTo("REGION");
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("T14 가게 점주가 지역별 배달팁을 전체 삭제하면 200이고 지역팁이 0행, 설정이 NONE이 되며 DELIVERY_TIP_REGION 이력이 1행 남는다")
    void ownerRemovesRegionTips() throws Exception {
        seedRegionTip();

        remove(REGIONS_PATH, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(countRows("SHOP_DELIVERY_TIP_REGION")).isZero();
        assertThat(loadSingleSetting().get("extra_tip_type")).isEqualTo("NONE");
        assertSingleChangeHistory("DELIVERY_TIP_REGION", "UPDATE");
    }

    private void seedWeekdayLunchScheduleTip() {
        fixtures.insertDeliveryTipSchedule(shopId, "WEEKDAY", LocalTime.of(11, 0), LocalTime.of(14, 0), 500);
    }

    private void seedRegionTip() {
        fixtures.insertDeliveryTipRegion(shopId, adminDongXId, 2000);
        fixtures.insertDeliveryTipSetting(shopId, "REGION", null, null, null);
    }

    private ResultActions remove(String path, String token) throws Exception {
        return mockMvc.perform(delete(path, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private Map<String, Object> loadSingleSetting() {
        List<Map<String, Object>> settings = jdbc.queryForList(
            "SELECT extra_tip_type, base_distance_meters, surcharge_unit, surcharge_amount "
                + "FROM SHOP_DELIVERY_TIP_SETTING WHERE shop_id = ?", shopId);
        assertThat(settings).hasSize(1);
        return settings.get(0);
    }

    private void assertSingleScheduleTip(String dayType, LocalTime startTime, LocalTime endTime, int tipAmount) {
        List<Map<String, Object>> schedules = jdbc.queryForList(
            "SELECT day_type, start_time, end_time, tip_amount FROM SHOP_DELIVERY_TIP_SCHEDULE WHERE shop_id = ?", shopId);
        assertThat(schedules).hasSize(1);
        Map<String, Object> schedule = schedules.get(0);
        assertThat(schedule.get("day_type")).isEqualTo(dayType);
        assertThat(schedule.get("start_time").toString()).startsWith(startTime.toString());
        assertThat(schedule.get("end_time").toString()).startsWith(endTime.toString());
        assertThat(((Number) schedule.get("tip_amount")).intValue()).isEqualTo(tipAmount);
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
