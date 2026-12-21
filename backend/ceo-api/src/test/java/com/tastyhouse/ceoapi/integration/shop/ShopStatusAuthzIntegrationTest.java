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

class ShopStatusAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String STATUS_PATH = "/api/shops/v1/{id}/status";
    private static final String HIDDEN_BODY = "{\"status\":\"HIDDEN\"}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("status-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("status-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "노출 상태 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "노출 상태 인가 통합 테스트 가게 2");
        long adminDongXId = fixtures.insertAdminDong("1168010100", "역삼1동");
        fixtures.insertAdminDong("1168010200", "역삼2동");
        fixtures.insertShopDeliveryArea(shopId, adminDongXId);
    }

    @Test
    @DisplayName("V1 다른 점주가 남의 가게를 노출정지하면 403 SHOP_ACCESS_DENIED이고 is_hidden이 0 그대로이며 이력이 없다")
    void otherOwnerCannotHideShop() throws Exception {
        updateStatus(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(isHidden()).isFalse();
        Integer historyCount = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, shopId);
        assertThat(historyCount).isZero();
    }

    @Test
    @DisplayName("V2 가게 점주가 자기 가게를 노출정지하면 200이고 is_hidden이 1이 되며 SHOP_VISIBILITY 이력이 1행 남는다")
    void ownerHidesShop() throws Exception {
        updateStatus(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(isHidden()).isTrue();
        List<Map<String, Object>> histories = jdbc.queryForList(
            "SELECT change_type, action_type, actor_type, actor_id FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", shopId);
        assertThat(histories).hasSize(1);
        Map<String, Object> history = histories.get(0);
        assertThat(history.get("change_type")).isEqualTo("SHOP_VISIBILITY");
        assertThat(history.get("action_type")).isEqualTo("UPDATE");
        assertThat(history.get("actor_type")).isEqualTo("CEO");
        assertThat(((Number) history.get("actor_id")).longValue()).isEqualTo(ownerCeoId);
    }

    private ResultActions updateStatus(String token) throws Exception {
        return mockMvc.perform(put(STATUS_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(HIDDEN_BODY));
    }

    private boolean isHidden() {
        Boolean hidden = jdbc.queryForObject("SELECT is_hidden FROM SHOP WHERE id = ?", Boolean.class, shopId);
        return Boolean.TRUE.equals(hidden);
    }
}
