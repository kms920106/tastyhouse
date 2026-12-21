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

class ShopMinOrderAmountAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String MIN_ORDER_AMOUNT_PATH = "/api/shops/v1/{id}/min-order-amount";
    private static final String MIN_ORDER_AMOUNT_BODY = "{\"minOrderAmount\":10000}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("min-order-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("min-order-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "최소주문금액 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "최소주문금액 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("X1 다른 점주가 남의 가게 최소주문금액을 바꾸면 403 SHOP_ACCESS_DENIED이고 최소주문금액이 0원 그대로이며 이력이 없다")
    void otherOwnerCannotChangeMinOrderAmount() throws Exception {
        send(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(minOrderAmount()).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("X2 가게 점주가 최소주문금액을 바꾸면 200이고 10,000원으로 바뀌며 MIN_ORDER_AMOUNT 이력이 1행 남는다")
    void ownerChangesMinOrderAmount() throws Exception {
        send(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(minOrderAmount()).isEqualTo(10000);
        assertSingleChangeHistory("MIN_ORDER_AMOUNT", "UPDATE");
    }

    private ResultActions send(String token) throws Exception {
        return mockMvc.perform(put(MIN_ORDER_AMOUNT_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(MIN_ORDER_AMOUNT_BODY));
    }

    private int minOrderAmount() {
        Integer amount = jdbc.queryForObject("SELECT min_order_amount FROM SHOP WHERE id = ?", Integer.class, shopId);
        return amount == null ? 0 : amount;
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
