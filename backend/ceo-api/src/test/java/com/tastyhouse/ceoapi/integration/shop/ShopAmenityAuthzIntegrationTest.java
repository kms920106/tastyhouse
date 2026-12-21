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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopAmenityAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String AMENITIES_PATH = "/api/shops/v1/{id}/amenities";
    private static final String AMENITY_PATH = "/api/shops/v1/{id}/amenities/{amenityCategoryId}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long categoryId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("amenity-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("amenity-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "편의시설 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "편의시설 인가 통합 테스트 가게 2");
        categoryId = fixtures.insertAmenityCategory("PARKING", "주차", 1);
    }

    @Test
    @DisplayName("E1 다른 점주가 남의 가게에 편의시설을 지정하면 403 SHOP_ACCESS_DENIED이고 편의시설이 0행이며 이력이 없다")
    void otherOwnerCannotAssignAmenity() throws Exception {
        assign(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(amenityCount()).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("E2 가게 점주가 편의시설을 지정하면 200이고 1행이 생기며 AMENITY CREATE 이력이 1행 남는다")
    void ownerAssignsAmenity() throws Exception {
        assign(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(amenityCount()).isEqualTo(1);
        assertSingleChangeHistory("AMENITY", "CREATE");
    }

    @Test
    @DisplayName("E3 다른 점주가 남의 가게 편의시설을 해제하면 403 SHOP_ACCESS_DENIED이고 1행이 남으며 이력이 없다")
    void otherOwnerCannotUnassignAmenity() throws Exception {
        fixtures.insertShopAmenity(shopId, categoryId);

        unassign(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(amenityCount()).isEqualTo(1);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("E4 가게 점주가 편의시설을 해제하면 200이고 0행이 되며 AMENITY DELETE 이력이 1행 남는다")
    void ownerUnassignsAmenity() throws Exception {
        fixtures.insertShopAmenity(shopId, categoryId);

        unassign(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(amenityCount()).isZero();
        assertSingleChangeHistory("AMENITY", "DELETE");
    }

    private ResultActions assign(String token) throws Exception {
        return mockMvc.perform(post(AMENITIES_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"amenityCategoryId\":" + categoryId + "}"));
    }

    private ResultActions unassign(String token) throws Exception {
        return mockMvc.perform(delete(AMENITY_PATH, shopId, categoryId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private int amenityCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_AMENITY WHERE shop_id = ?", Integer.class, shopId);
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
