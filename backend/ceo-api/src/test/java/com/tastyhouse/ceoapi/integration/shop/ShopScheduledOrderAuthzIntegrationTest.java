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

class ShopScheduledOrderAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String SCHEDULED_ORDER_PATH = "/api/shops/v1/{id}/scheduled-order";
    private static final String SCHEDULED_ORDER_BODY = "{\"enabled\":true}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("scheduled-order-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("scheduled-order-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "예약주문 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "예약주문 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("O1 다른 점주가 남의 가게 예약주문을 켜면 403 SHOP_ACCESS_DENIED이고 scheduled_order_enabled가 0 그대로이며 이력이 없다")
    void otherOwnerCannotEnableScheduledOrder() throws Exception {
        send(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(scheduledOrderEnabled()).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("O2 가게 점주가 예약주문을 켜면 200이고 scheduled_order_enabled가 1이 되며 SCHEDULED_ORDER UPDATE 이력이 1행 남는다")
    void ownerEnablesScheduledOrder() throws Exception {
        send(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(scheduledOrderEnabled()).isEqualTo(1);
        assertSingleChangeHistory("SCHEDULED_ORDER", "UPDATE");
    }

    private ResultActions send(String token) throws Exception {
        return mockMvc.perform(put(SCHEDULED_ORDER_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(SCHEDULED_ORDER_BODY));
    }

    private int scheduledOrderEnabled() {
        Integer value = jdbc.queryForObject(
            "SELECT scheduled_order_enabled FROM SHOP WHERE id = ?", Integer.class, shopId);
        return value == null ? 0 : value;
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
