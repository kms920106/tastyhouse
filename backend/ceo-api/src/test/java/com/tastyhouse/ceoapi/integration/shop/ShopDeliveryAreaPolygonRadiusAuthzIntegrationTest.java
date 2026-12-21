package com.tastyhouse.ceoapi.integration.shop;

import java.math.BigDecimal;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopDeliveryAreaPolygonRadiusAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String POLYGON_PATH = "/api/shops/v1/{id}/delivery-areas/polygon";
    private static final String RADIUS_PATH = "/api/shops/v1/{id}/delivery-areas/radius";
    private static final BigDecimal SHOP_LATITUDE = new BigDecimal("37.500000");
    private static final BigDecimal SHOP_LONGITUDE = new BigDecimal("127.000000");
    private static final String POLYGON_BODY = "{\"rings\":[["
        + "{\"latitude\":37.49,\"longitude\":126.99},"
        + "{\"latitude\":37.49,\"longitude\":127.01},"
        + "{\"latitude\":37.51,\"longitude\":127.01},"
        + "{\"latitude\":37.51,\"longitude\":126.99}"
        + "]]}";
    private static final String STORED_RINGS =
        "126.990000 37.490000,127.010000 37.490000,127.010000 37.510000,126.990000 37.510000";
    private static final String RADIUS_BODY = "{\"radiusMeters\":1000,\"replace\":false}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long adminDongZId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("polygon-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("polygon-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "도형 반경 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "도형 반경 인가 통합 테스트 가게 2");
        adminDongZId = fixtures.insertAdminDong("1168010300", "역삼3동", SHOP_LATITUDE, SHOP_LONGITUDE);
        assertShopLocatedAtAdminDongZ();
    }

    @Test
    @DisplayName("G1 다른 점주가 남의 가게 배달지역 도형을 저장하면 403 SHOP_ACCESS_DENIED이고 도형·배달지역·이력이 생기지 않는다")
    void otherOwnerCannotSavePolygon() throws Exception {
        savePolygon(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(countRows("SHOP_DELIVERY_AREA_POLYGON")).isZero();
        assertThat(countRows("SHOP_DELIVERY_AREA")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("G2 가게 점주가 배달지역 도형을 저장하면 200이고 도형 1행과 행정동 Z POLYGON 배달지역, DELIVERY_AREA_POLYGON 이력이 1행씩 남는다")
    void ownerSavesPolygon() throws Exception {
        savePolygon(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> polygons = jdbc.queryForList(
            "SELECT ring_count, vertex_count FROM SHOP_DELIVERY_AREA_POLYGON WHERE shop_id = ?", shopId);
        assertThat(polygons).hasSize(1);
        assertThat(((Number) polygons.get(0).get("ring_count")).intValue()).isEqualTo(1);
        assertThat(((Number) polygons.get(0).get("vertex_count")).intValue()).isEqualTo(4);
        assertSingleDeliveryArea("POLYGON");
        assertSingleChangeHistory("DELIVERY_AREA_POLYGON", "UPDATE");
    }

    @Test
    @DisplayName("G3 다른 점주가 남의 가게 배달지역 도형을 삭제하면 403 SHOP_ACCESS_DENIED이고 도형과 POLYGON 배달지역이 남으며 이력이 없다")
    void otherOwnerCannotDeletePolygon() throws Exception {
        seedStoredPolygon();

        deletePolygon(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(countRows("SHOP_DELIVERY_AREA_POLYGON")).isEqualTo(1);
        assertSingleDeliveryArea("POLYGON");
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("G4 가게 점주가 배달지역 도형을 삭제하면 200이고 도형과 POLYGON 배달지역이 지워지며 DELIVERY_AREA_POLYGON DELETE 이력이 1행 남는다")
    void ownerDeletesPolygon() throws Exception {
        seedStoredPolygon();

        deletePolygon(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(countRows("SHOP_DELIVERY_AREA_POLYGON")).isZero();
        assertThat(countRows("SHOP_DELIVERY_AREA")).isZero();
        assertSingleChangeHistory("DELIVERY_AREA_POLYGON", "DELETE");
    }

    @Test
    @DisplayName("G5 다른 점주가 남의 가게에 반경 배달지역을 적용하면 403 SHOP_ACCESS_DENIED이고 배달지역과 이력이 생기지 않는다")
    void otherOwnerCannotApplyRadius() throws Exception {
        applyRadius(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(countRows("SHOP_DELIVERY_AREA")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("G6 가게 점주가 반경 배달지역을 적용하면 200이고 추가 1건으로 행정동 Z MANUAL 배달지역과 DELIVERY_AREA_RADIUS 이력이 1행씩 남는다")
    void ownerAppliesRadius() throws Exception {
        applyRadius(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.addedCount").value(1));

        assertSingleDeliveryArea("MANUAL");
        assertSingleChangeHistory("DELIVERY_AREA_RADIUS", "UPDATE");
    }

    private void seedStoredPolygon() {
        fixtures.insertDeliveryAreaPolygon(shopId, STORED_RINGS, SHOP_LATITUDE, SHOP_LONGITUDE, 1600, 1, 4);
        fixtures.insertShopDeliveryArea(shopId, adminDongZId, "POLYGON");
    }

    private ResultActions savePolygon(String token) throws Exception {
        return mockMvc.perform(put(POLYGON_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(POLYGON_BODY));
    }

    private ResultActions deletePolygon(String token) throws Exception {
        return mockMvc.perform(delete(POLYGON_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions applyRadius(String token) throws Exception {
        return mockMvc.perform(post(RADIUS_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(RADIUS_BODY));
    }

    private void assertShopLocatedAtAdminDongZ() {
        Map<String, Object> location = jdbc.queryForMap("SELECT latitude, longitude FROM SHOP WHERE id = ?", shopId);
        assertThat(new BigDecimal(location.get("latitude").toString())).isEqualByComparingTo(SHOP_LATITUDE);
        assertThat(new BigDecimal(location.get("longitude").toString())).isEqualByComparingTo(SHOP_LONGITUDE);
    }

    private void assertSingleDeliveryArea(String source) {
        List<Map<String, Object>> areas = jdbc.queryForList(
            "SELECT admin_dong_id, source FROM SHOP_DELIVERY_AREA WHERE shop_id = ?", shopId);
        assertThat(areas).hasSize(1);
        assertThat(((Number) areas.get(0).get("admin_dong_id")).longValue()).isEqualTo(adminDongZId);
        assertThat(areas.get(0).get("source")).isEqualTo(source);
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
