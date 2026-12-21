package com.tastyhouse.ceoapi.integration.shop;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopSuspensionAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String SUSPENSION_CREATE_PATH = "/api/shops/v1/{id}/suspensions";
    private static final String SUSPENSION_RELEASE_PATH = "/api/shops/v1/{id}/suspensions/{suspensionId}/release";
    private static final String SUSPENSION_BULK_PATH = "/api/shops/v1/suspensions/bulk";
    private static final String SUSPENSION_FIELDS =
        "\"reason\":\"BAD_WEATHER\",\"startAt\":\"2027-01-10T09:00:00\",\"endAt\":\"2027-01-10T18:00:00\"";
    private static final String SUSPENSION_CREATE_BODY = "{" + SUSPENSION_FIELDS + "}";
    private static final LocalDateTime SEED_START_AT = LocalDateTime.of(2027, 1, 10, 9, 0);
    private static final LocalDateTime SEED_END_AT = LocalDateTime.of(2027, 1, 10, 18, 0);

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long otherShopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("suspension-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("suspension-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "주문정지 인가 통합 테스트 가게 1");
        otherShopId = fixtures.insertShop(otherCeoId, "주문정지 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("S1 다른 점주가 남의 가게 주문을 정지하면 403 SHOP_ACCESS_DENIED이고 정지가 0행이며 이력이 없다")
    void otherOwnerCannotCreateSuspension() throws Exception {
        send(post(SUSPENSION_CREATE_PATH, shopId), SUSPENSION_CREATE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(suspensionCount(shopId)).isZero();
        assertThat(changeHistoryCount(shopId)).isZero();
    }

    @Test
    @DisplayName("S2 가게 점주가 주문을 정지하면 200이고 id 1개가 반환되어 주문 수단 NULL 정지 1행과 ORDER_SUSPENSION CREATE 이력 1행이 남는다")
    void ownerCreatesSuspension() throws Exception {
        send(post(SUSPENSION_CREATE_PATH, shopId), SUSPENSION_CREATE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT order_method, reason FROM SHOP_SUSPENSION WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("order_method")).isNull();
        assertThat(rows.get(0).get("reason")).isEqualTo("BAD_WEATHER");
        assertSingleChangeHistory("ORDER_SUSPENSION", "CREATE");
    }

    @Test
    @DisplayName("S3 다른 점주가 남의 가게 주문정지를 해제하면 403 SHOP_ACCESS_DENIED이고 released_at이 NULL 그대로이며 이력이 없다")
    void otherOwnerCannotReleaseSuspension() throws Exception {
        long suspensionId = fixtures.insertSuspension(shopId, "BAD_WEATHER", SEED_START_AT, SEED_END_AT);

        sendWithoutBody(patch(SUSPENSION_RELEASE_PATH, shopId, suspensionId), tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(releasedAt(suspensionId)).isNull();
        assertThat(changeHistoryCount(shopId)).isZero();
    }

    @Test
    @DisplayName("S4 가게 점주가 주문정지를 해제하면 200이고 released_at이 기록되며 ORDER_SUSPENSION DELETE 이력이 1행 남는다")
    void ownerReleasesSuspension() throws Exception {
        long suspensionId = fixtures.insertSuspension(shopId, "BAD_WEATHER", SEED_START_AT, SEED_END_AT);

        sendWithoutBody(patch(SUSPENSION_RELEASE_PATH, shopId, suspensionId), tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(releasedAt(suspensionId)).isNotNull();
        assertSingleChangeHistory("ORDER_SUSPENSION", "DELETE");
    }

    @Test
    @DisplayName("S5 점주가 일괄 정지 목록에 남의 가게만 넣으면 403 SHOP_ACCESS_DENIED이고 남의 가게 정지가 0행이다 (허용 대조는 S6)")
    void bulkSuspensionRejectsOtherShop() throws Exception {
        send(post(SUSPENSION_BULK_PATH), bulkBody(otherShopId), tokens.ceo(ownerCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(suspensionCount(otherShopId)).isZero();
        assertThat(changeHistoryCount(otherShopId)).isZero();
    }

    @Test
    @DisplayName("S6 점주가 일괄 정지 목록에 자기 가게만 넣으면 200이고 정지 1행과 ORDER_SUSPENSION CREATE 이력 1행이 남는다 (S5·S7의 허용 대조)")
    void bulkSuspensionCreatesForOwnShop() throws Exception {
        send(post(SUSPENSION_BULK_PATH), bulkBody(shopId), tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));

        assertThat(suspensionCount(shopId)).isEqualTo(1);
        assertSingleChangeHistory("ORDER_SUSPENSION", "CREATE");
    }

    @Test
    @DisplayName("S7 점주가 일괄 정지 목록에 자기 가게 뒤에 남의 가게를 넣으면 403이고 먼저 쓰인 자기 가게 정지·이력까지 롤백되어 두 가게 모두 0행이다 (허용 대조는 S6)")
    void bulkSuspensionRollsBackOwnShopWhenLaterShopIsDenied() throws Exception {
        send(post(SUSPENSION_BULK_PATH), bulkBody(shopId, otherShopId), tokens.ceo(ownerCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(suspensionCount(shopId)).isZero();
        assertThat(suspensionCount(otherShopId)).isZero();
        assertThat(changeHistoryCount(shopId)).isZero();
        assertThat(changeHistoryCount(otherShopId)).isZero();
    }

    @Test
    @DisplayName("S8 점주가 자기 가게 경로로 남의 가게 주문정지 id를 해제하면 404 SHOP_SUSPENSION_NOT_FOUND이고 released_at이 NULL 그대로이며 이력이 없다")
    void ownerCannotReleaseOtherShopSuspensionThroughOwnShopPath() throws Exception {
        long otherSuspensionId = fixtures.insertSuspension(otherShopId, "BAD_WEATHER", SEED_START_AT, SEED_END_AT);

        sendWithoutBody(patch(SUSPENSION_RELEASE_PATH, shopId, otherSuspensionId), tokens.ceo(ownerCeoId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("SHOP_SUSPENSION_NOT_FOUND"));

        assertThat(releasedAt(otherSuspensionId)).isNull();
        assertThat(changeHistoryCount(shopId)).isZero();
        assertThat(changeHistoryCount(otherShopId)).isZero();
    }

    private String bulkBody(long... shopIds) {
        StringBuilder ids = new StringBuilder();
        for (long id : shopIds) {
            if (!ids.isEmpty()) {
                ids.append(',');
            }
            ids.append(id);
        }
        return "{\"shopIds\":[" + ids + "]," + SUSPENSION_FIELDS + "}";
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

    private int suspensionCount(long targetShopId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_SUSPENSION WHERE shop_id = ?", Integer.class, targetShopId);
        return count == null ? 0 : count;
    }

    private Object releasedAt(long suspensionId) {
        return jdbc.queryForMap("SELECT released_at FROM SHOP_SUSPENSION WHERE id = ?", suspensionId).get("released_at");
    }

    private int changeHistoryCount(long targetShopId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, targetShopId);
        return count == null ? 0 : count;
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
