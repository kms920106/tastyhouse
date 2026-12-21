package com.tastyhouse.ceoapi.integration.shop;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopClosureDeleteAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String CLOSED_DAY_DELETE_PATH = "/api/shops/v1/closed-days/{closedDayId}";
    private static final String TEMPORARY_CLOSURE_DELETE_PATH = "/api/shops/v1/temporary-closures/{temporaryClosureId}";
    private static final long MISSING_CLOSED_DAY_ID = 999999L;

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("closure-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("closure-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "휴무 삭제 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "휴무 삭제 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("I1 다른 점주가 가게 id 없는 경로로 남의 정기휴무를 삭제하면 403 SHOP_ACCESS_DENIED이고 휴무 행이 남으며 이력이 없다")
    void otherOwnerCannotDeleteClosedDay() throws Exception {
        long closedDayId = fixtures.insertClosedDay(shopId, "EVERY_WEEK_MONDAY");

        deleteClosedDay(closedDayId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowExists("SHOP_CLOSED_DAY", closedDayId)).isTrue();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("I2 가게 점주가 정기휴무를 삭제하면 200이고 휴무 행이 지워지며 CLOSED_DAY DELETE 이력이 1행 남는다")
    void ownerDeletesClosedDay() throws Exception {
        long closedDayId = fixtures.insertClosedDay(shopId, "EVERY_WEEK_MONDAY");

        deleteClosedDay(closedDayId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(rowExists("SHOP_CLOSED_DAY", closedDayId)).isFalse();
        assertSingleChangeHistory("CLOSED_DAY", "DELETE");
    }

    @Test
    @DisplayName("I3 다른 점주가 가게 id 없는 경로로 남의 임시휴무를 삭제하면 403 SHOP_ACCESS_DENIED이고 임시휴무 행이 남으며 이력이 없다")
    void otherOwnerCannotDeleteTemporaryClosure() throws Exception {
        long temporaryClosureId = insertTemporaryClosure();

        deleteTemporaryClosure(temporaryClosureId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowExists("SHOP_TEMPORARY_CLOSURE", temporaryClosureId)).isTrue();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("I4 가게 점주가 임시휴무를 삭제하면 200이고 임시휴무 행이 지워지며 TEMPORARY_CLOSURE DELETE 이력이 1행 남는다")
    void ownerDeletesTemporaryClosure() throws Exception {
        long temporaryClosureId = insertTemporaryClosure();

        deleteTemporaryClosure(temporaryClosureId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(rowExists("SHOP_TEMPORARY_CLOSURE", temporaryClosureId)).isFalse();
        assertSingleChangeHistory("TEMPORARY_CLOSURE", "DELETE");
    }

    @Test
    @DisplayName("I11 존재하지 않는 정기휴무 id를 삭제하면 현행대로 200이고 변경 이력이 전혀 남지 않는다")
    void deletingMissingClosedDayIsNoOp() throws Exception {
        deleteClosedDay(MISSING_CLOSED_DAY_ID, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY", Integer.class);
        assertThat(count).isZero();
    }

    private long insertTemporaryClosure() {
        return fixtures.insertTemporaryClosure(shopId, LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 12));
    }

    private ResultActions deleteClosedDay(long closedDayId, String token) throws Exception {
        return mockMvc.perform(delete(CLOSED_DAY_DELETE_PATH, closedDayId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions deleteTemporaryClosure(long temporaryClosureId, String token) throws Exception {
        return mockMvc.perform(delete(TEMPORARY_CLOSURE_DELETE_PATH, temporaryClosureId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private boolean rowExists(String table, long id) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE id = ?", Integer.class, id);
        return count != null && count > 0;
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
