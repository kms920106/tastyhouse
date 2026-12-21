package com.tastyhouse.ceoapi.integration.shop;

import java.sql.Date;
import java.time.LocalDate;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopClosedDayAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String HOLIDAY_CLOSURE_PATH = "/api/shops/v1/{id}/closed-days/holiday";
    private static final String CLOSED_DAY_CREATE_PATH = "/api/shops/v1/{id}/closed-days";
    private static final String TEMPORARY_CLOSURE_CREATE_PATH = "/api/shops/v1/{id}/temporary-closures";
    private static final String HOLIDAY_CLOSURE_BODY = "{\"closedOnPublicHolidays\":true}";
    private static final String CLOSED_DAY_CREATE_BODY = "{\"closedDayType\":\"EVERY_WEEK_MONDAY\"}";
    private static final String TEMPORARY_CLOSURE_CREATE_BODY = "{\"startDate\":\"2027-01-10\",\"endDate\":\"2027-01-12\"}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("closed-day-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("closed-day-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "휴무 설정 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "휴무 설정 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("C1 다른 점주가 남의 가게 공휴일 휴무를 켜면 403 SHOP_ACCESS_DENIED이고 is_closed_on_public_holidays가 0 그대로이며 이력이 없다")
    void otherOwnerCannotChangeHolidayClosure() throws Exception {
        send(put(HOLIDAY_CLOSURE_PATH, shopId), HOLIDAY_CLOSURE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(closedOnPublicHolidays()).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("C2 가게 점주가 공휴일 휴무를 켜면 200이고 is_closed_on_public_holidays가 1이 되며 HOLIDAY_CLOSURE UPDATE 이력이 1행 남는다")
    void ownerChangesHolidayClosure() throws Exception {
        send(put(HOLIDAY_CLOSURE_PATH, shopId), HOLIDAY_CLOSURE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(closedOnPublicHolidays()).isEqualTo(1);
        assertSingleChangeHistory("HOLIDAY_CLOSURE", "UPDATE");
    }

    @Test
    @DisplayName("C3 다른 점주가 남의 가게에 정기휴무를 추가하면 403 SHOP_ACCESS_DENIED이고 정기휴무가 0행이며 이력이 없다")
    void otherOwnerCannotCreateClosedDay() throws Exception {
        send(post(CLOSED_DAY_CREATE_PATH, shopId), CLOSED_DAY_CREATE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_CLOSED_DAY")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("C4 가게 점주가 정기휴무를 추가하면 200이고 새 id가 반환되어 1행이 생기며 CLOSED_DAY CREATE 이력이 1행 남는다")
    void ownerCreatesClosedDay() throws Exception {
        MvcResult result = send(post(CLOSED_DAY_CREATE_PATH, shopId), CLOSED_DAY_CREATE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andReturn();

        long createdId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data")).longValue();
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, closed_day_type FROM SHOP_CLOSED_DAY WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(((Number) rows.get(0).get("id")).longValue()).isEqualTo(createdId);
        assertThat(rows.get(0).get("closed_day_type")).isEqualTo("EVERY_WEEK_MONDAY");
        assertSingleChangeHistory("CLOSED_DAY", "CREATE");
    }

    @Test
    @DisplayName("C5 다른 점주가 남의 가게에 임시휴무를 추가하면 403 SHOP_ACCESS_DENIED이고 임시휴무가 0행이며 이력이 없다")
    void otherOwnerCannotCreateTemporaryClosure() throws Exception {
        send(post(TEMPORARY_CLOSURE_CREATE_PATH, shopId), TEMPORARY_CLOSURE_CREATE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_TEMPORARY_CLOSURE")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("C6 가게 점주가 임시휴무를 추가하면 200이고 2027-01-10~2027-01-12 1행이 생기며 TEMPORARY_CLOSURE CREATE 이력이 1행 남는다")
    void ownerCreatesTemporaryClosure() throws Exception {
        send(post(TEMPORARY_CLOSURE_CREATE_PATH, shopId), TEMPORARY_CLOSURE_CREATE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT start_date, end_date FROM SHOP_TEMPORARY_CLOSURE WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(((Date) rows.get(0).get("start_date")).toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 10));
        assertThat(((Date) rows.get(0).get("end_date")).toLocalDate()).isEqualTo(LocalDate.of(2027, 1, 12));
        assertSingleChangeHistory("TEMPORARY_CLOSURE", "CREATE");
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body, String token) throws Exception {
        return mockMvc.perform(request
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private int closedOnPublicHolidays() {
        Integer value = jdbc.queryForObject(
            "SELECT is_closed_on_public_holidays FROM SHOP WHERE id = ?", Integer.class, shopId);
        return value == null ? 0 : value;
    }

    private int shopRowCount(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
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
