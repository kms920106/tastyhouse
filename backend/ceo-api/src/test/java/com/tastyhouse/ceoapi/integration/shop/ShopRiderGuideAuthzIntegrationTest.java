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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopRiderGuideAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String VISIT_GUIDE_PATH = "/api/shops/v1/{id}/rider-guide/visit-guide";
    private static final String PICKUP_LOCATION_PATH = "/api/shops/v1/{id}/rider-guide/pickup-location";
    private static final String VISIT_GUIDE = "정문으로 들어와 카운터에서 받아가세요";
    private static final String VISIT_GUIDE_BODY = "{\"visitGuide\":\"" + VISIT_GUIDE + "\"}";
    private static final String PICKUP_ROAD_ADDRESS = "서울시 강남구 테헤란로 1";
    private static final String PICKUP_LOCATION_BODY =
        "{\"roadAddress\":\"" + PICKUP_ROAD_ADDRESS + "\",\"latitude\":37.5,\"longitude\":127.0}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("rider-guide-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("rider-guide-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "라이더 안내 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "라이더 안내 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("L1 다른 점주가 남의 가게 라이더 방문 안내를 바꾸면 403 SHOP_ACCESS_DENIED이고 라이더 안내가 0행이며 이력이 없다")
    void otherOwnerCannotUpdateVisitGuide() throws Exception {
        sendJson(VISIT_GUIDE_PATH, VISIT_GUIDE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(riderGuideCount()).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("L2 가게 점주가 라이더 방문 안내를 바꾸면 200이고 1행이 생기며 RIDER_VISIT_GUIDE UPDATE 이력이 1행 남는다")
    void ownerUpdatesVisitGuide() throws Exception {
        sendJson(VISIT_GUIDE_PATH, VISIT_GUIDE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT visit_guide FROM SHOP_RIDER_GUIDE WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("visit_guide")).isEqualTo(VISIT_GUIDE);
        assertSingleChangeHistory("RIDER_VISIT_GUIDE", "UPDATE");
    }

    @Test
    @DisplayName("L3 다른 점주가 남의 가게 픽업 위치를 바꾸면 403 SHOP_ACCESS_DENIED이고 라이더 안내가 0행이며 이력이 없다")
    void otherOwnerCannotUpdatePickupLocation() throws Exception {
        sendJson(PICKUP_LOCATION_PATH, PICKUP_LOCATION_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(riderGuideCount()).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("L4 가게 점주가 픽업 위치를 바꾸면 200이고 픽업 도로명주소가 반영되며 RIDER_PICKUP_LOCATION UPDATE 이력이 1행 남는다")
    void ownerUpdatesPickupLocation() throws Exception {
        sendJson(PICKUP_LOCATION_PATH, PICKUP_LOCATION_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(pickupRoadAddress()).isEqualTo(PICKUP_ROAD_ADDRESS);
        assertSingleChangeHistory("RIDER_PICKUP_LOCATION", "UPDATE");
    }

    @Test
    @DisplayName("L5 다른 점주가 남의 가게 픽업 위치를 삭제하면 403 SHOP_ACCESS_DENIED이고 픽업 주소가 그대로이며 이력이 없다")
    void otherOwnerCannotDeletePickupLocation() throws Exception {
        fixtures.insertRiderGuide(shopId, PICKUP_ROAD_ADDRESS);

        deletePickupLocation(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(pickupRoadAddress()).isEqualTo(PICKUP_ROAD_ADDRESS);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("L6 가게 점주가 픽업 위치를 삭제하면 200이고 픽업 주소가 비워지며 RIDER_PICKUP_LOCATION DELETE 이력이 1행 남는다")
    void ownerDeletesPickupLocation() throws Exception {
        fixtures.insertRiderGuide(shopId, PICKUP_ROAD_ADDRESS);

        deletePickupLocation(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(pickupRoadAddress()).isNull();
        assertSingleChangeHistory("RIDER_PICKUP_LOCATION", "DELETE");
    }

    private ResultActions sendJson(String path, String body, String token) throws Exception {
        return mockMvc.perform(put(path, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultActions deletePickupLocation(String token) throws Exception {
        return mockMvc.perform(delete(PICKUP_LOCATION_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private int riderGuideCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_RIDER_GUIDE WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
    }

    private String pickupRoadAddress() {
        List<String> addresses = jdbc.queryForList(
            "SELECT pickup_road_address FROM SHOP_RIDER_GUIDE WHERE shop_id = ?", String.class, shopId);
        assertThat(addresses).hasSize(1);
        return addresses.get(0);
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
