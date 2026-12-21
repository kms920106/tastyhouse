package com.tastyhouse.ceoapi.integration.shop;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopBusinessHourAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String BUSINESS_HOUR_CREATE_PATH = "/api/shops/v1/{id}/business-hours";
    private static final String BUSINESS_HOUR_ROW_PATH = "/api/shops/v1/business-hours/{businessHourId}";
    private static final String BREAK_TIME_CREATE_PATH = "/api/shops/v1/{id}/break-times";
    private static final String BREAK_TIME_ROW_PATH = "/api/shops/v1/break-times/{breakTimeId}";
    private static final String BUSINESS_HOUR_CREATE_BODY =
        "{\"dayType\":\"MONDAY\",\"openTime\":\"10:00:00\",\"closeTime\":\"20:00:00\",\"isClosed\":false,\"is24Hours\":false}";
    private static final String BUSINESS_HOUR_UPDATE_BODY =
        "{\"dayType\":\"WEEKDAY\",\"openTime\":\"08:00:00\",\"closeTime\":\"21:00:00\",\"isClosed\":false,\"is24Hours\":false}";
    private static final String BREAK_TIME_CREATE_BODY =
        "{\"dayType\":\"WEEKDAY\",\"startTime\":\"15:00:00\",\"endTime\":\"17:00:00\"}";
    private static final String BREAK_TIME_UPDATE_BODY =
        "{\"dayType\":\"WEEKDAY\",\"startTime\":\"14:00:00\",\"endTime\":\"16:00:00\"}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long businessHourId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("business-hour-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("business-hour-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "영업시간 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "영업시간 인가 통합 테스트 가게 2");
        businessHourId = fixtures.insertBusinessHour(shopId, "WEEKDAY", LocalTime.of(9, 0), LocalTime.of(22, 0));
    }

    @Test
    @DisplayName("H1 다른 점주가 남의 가게에 영업시간을 추가하면 403 SHOP_ACCESS_DENIED이고 영업시간이 시드 1행 그대로이며 이력이 없다")
    void otherOwnerCannotCreateBusinessHour() throws Exception {
        send(post(BUSINESS_HOUR_CREATE_PATH, shopId), BUSINESS_HOUR_CREATE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_BUSINESS_HOUR")).isEqualTo(1);
        assertThat(rowExists("SHOP_BUSINESS_HOUR", businessHourId)).isTrue();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("H2 가게 점주가 영업시간을 추가하면 200이고 새 id가 반환되어 2행이 되며 BUSINESS_HOUR CREATE 이력이 1행 남는다")
    void ownerCreatesBusinessHour() throws Exception {
        MvcResult result = send(post(BUSINESS_HOUR_CREATE_PATH, shopId), BUSINESS_HOUR_CREATE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andReturn();

        long createdId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data")).longValue();
        assertThat(rowExists("SHOP_BUSINESS_HOUR", createdId)).isTrue();
        assertThat(shopRowCount("SHOP_BUSINESS_HOUR")).isEqualTo(2);
        assertSingleChangeHistory("BUSINESS_HOUR", "CREATE");
    }

    @Test
    @DisplayName("H3 다른 점주가 가게 id 없는 경로로 남의 영업시간을 수정하면 403 SHOP_ACCESS_DENIED이고 09:00~22:00 그대로이며 이력이 없다")
    void otherOwnerCannotUpdateBusinessHour() throws Exception {
        send(put(BUSINESS_HOUR_ROW_PATH, businessHourId), BUSINESS_HOUR_UPDATE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertTimeRange("SHOP_BUSINESS_HOUR", "open_time", "close_time", businessHourId, LocalTime.of(9, 0), LocalTime.of(22, 0));
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("H4 가게 점주가 영업시간을 수정하면 200이고 08:00~21:00으로 바뀌며 BUSINESS_HOUR UPDATE 이력이 1행 남는다")
    void ownerUpdatesBusinessHour() throws Exception {
        send(put(BUSINESS_HOUR_ROW_PATH, businessHourId), BUSINESS_HOUR_UPDATE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertTimeRange("SHOP_BUSINESS_HOUR", "open_time", "close_time", businessHourId, LocalTime.of(8, 0), LocalTime.of(21, 0));
        assertSingleChangeHistory("BUSINESS_HOUR", "UPDATE");
    }

    @Test
    @DisplayName("H5 다른 점주가 가게 id 없는 경로로 남의 영업시간을 삭제하면 403 SHOP_ACCESS_DENIED이고 영업시간 행이 남으며 이력이 없다")
    void otherOwnerCannotDeleteBusinessHour() throws Exception {
        sendWithoutBody(delete(BUSINESS_HOUR_ROW_PATH, businessHourId), tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowExists("SHOP_BUSINESS_HOUR", businessHourId)).isTrue();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("H6 가게 점주가 영업시간을 삭제하면 200이고 영업시간 행이 지워지며 BUSINESS_HOUR DELETE 이력이 1행 남는다")
    void ownerDeletesBusinessHour() throws Exception {
        sendWithoutBody(delete(BUSINESS_HOUR_ROW_PATH, businessHourId), tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(rowExists("SHOP_BUSINESS_HOUR", businessHourId)).isFalse();
        assertSingleChangeHistory("BUSINESS_HOUR", "DELETE");
    }

    @Test
    @DisplayName("H7 다른 점주가 남의 가게에 브레이크타임을 추가하면 403 SHOP_ACCESS_DENIED이고 브레이크타임이 0행이며 이력이 없다")
    void otherOwnerCannotCreateBreakTime() throws Exception {
        send(post(BREAK_TIME_CREATE_PATH, shopId), BREAK_TIME_CREATE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_BREAK_TIME")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("H8 가게 점주가 브레이크타임을 추가하면 200이고 1행이 생기며 BREAK_TIME CREATE 이력이 1행 남는다")
    void ownerCreatesBreakTime() throws Exception {
        send(post(BREAK_TIME_CREATE_PATH, shopId), BREAK_TIME_CREATE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(shopRowCount("SHOP_BREAK_TIME")).isEqualTo(1);
        assertSingleChangeHistory("BREAK_TIME", "CREATE");
    }

    @Test
    @DisplayName("H9 다른 점주가 가게 id 없는 경로로 남의 브레이크타임을 수정하면 403 SHOP_ACCESS_DENIED이고 15:00~17:00 그대로이며 이력이 없다")
    void otherOwnerCannotUpdateBreakTime() throws Exception {
        long breakTimeId = insertBreakTime();

        send(put(BREAK_TIME_ROW_PATH, breakTimeId), BREAK_TIME_UPDATE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertTimeRange("SHOP_BREAK_TIME", "start_time", "end_time", breakTimeId, LocalTime.of(15, 0), LocalTime.of(17, 0));
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("H10 가게 점주가 브레이크타임을 수정하면 200이고 14:00~16:00으로 바뀌며 BREAK_TIME UPDATE 이력이 1행 남는다")
    void ownerUpdatesBreakTime() throws Exception {
        long breakTimeId = insertBreakTime();

        send(put(BREAK_TIME_ROW_PATH, breakTimeId), BREAK_TIME_UPDATE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertTimeRange("SHOP_BREAK_TIME", "start_time", "end_time", breakTimeId, LocalTime.of(14, 0), LocalTime.of(16, 0));
        assertSingleChangeHistory("BREAK_TIME", "UPDATE");
    }

    @Test
    @DisplayName("H11 다른 점주가 가게 id 없는 경로로 남의 브레이크타임을 삭제하면 403 SHOP_ACCESS_DENIED이고 브레이크타임 행이 남으며 이력이 없다")
    void otherOwnerCannotDeleteBreakTime() throws Exception {
        long breakTimeId = insertBreakTime();

        sendWithoutBody(delete(BREAK_TIME_ROW_PATH, breakTimeId), tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowExists("SHOP_BREAK_TIME", breakTimeId)).isTrue();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("H12 가게 점주가 브레이크타임을 삭제하면 200이고 브레이크타임 행이 지워지며 BREAK_TIME DELETE 이력이 1행 남는다")
    void ownerDeletesBreakTime() throws Exception {
        long breakTimeId = insertBreakTime();

        sendWithoutBody(delete(BREAK_TIME_ROW_PATH, breakTimeId), tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(rowExists("SHOP_BREAK_TIME", breakTimeId)).isFalse();
        assertSingleChangeHistory("BREAK_TIME", "DELETE");
    }

    private long insertBreakTime() {
        return fixtures.insertBreakTime(shopId, "WEEKDAY", LocalTime.of(15, 0), LocalTime.of(17, 0));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body, String token) throws Exception {
        return mockMvc.perform(request
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultActions sendWithoutBody(MockHttpServletRequestBuilder request, String token) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private boolean rowExists(String table, long id) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id = ?", Integer.class, id);
        return count != null && count > 0;
    }

    private int shopRowCount(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
    }

    private void assertTimeRange(
        String table,
        String startColumn,
        String endColumn,
        long id,
        LocalTime expectedStart,
        LocalTime expectedEnd
    ) {
        Map<String, Object> row = jdbc.queryForMap(
            "SELECT " + startColumn + " AS start_value, " + endColumn + " AS end_value FROM " + table + " WHERE id = ?", id);
        assertThat(row.get("start_value").toString()).startsWith(expectedStart.toString());
        assertThat(row.get("end_value").toString()).startsWith(expectedEnd.toString());
    }

    private void assertNoChangeHistory() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, shopId);
        assertThat(count).isZero();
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
