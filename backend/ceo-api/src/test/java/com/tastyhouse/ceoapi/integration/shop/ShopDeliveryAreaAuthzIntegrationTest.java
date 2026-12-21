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

class ShopDeliveryAreaAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String CREATE_PATH = "/api/shops/v1/{id}/delivery-areas";
    private static final String DELETE_PATH = "/api/shops/v1/delivery-areas/{deliveryAreaId}";
    private static final String BULK_CREATE_PATH = "/api/shops/v1/{id}/delivery-areas/bulk";
    private static final String BULK_DELETE_PATH = "/api/shops/v1/{id}/delivery-areas/bulk-delete";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long adminDongXId;
    private long adminDongYId;
    private long deliveryAreaXId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("area-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("area-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "배달지역 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "배달지역 인가 통합 테스트 가게 2");
        adminDongXId = fixtures.insertAdminDong("1168010100", "역삼1동");
        adminDongYId = fixtures.insertAdminDong("1168010200", "역삼2동");
        deliveryAreaXId = fixtures.insertShopDeliveryArea(shopId, adminDongXId);
    }

    @Test
    @DisplayName("D1 다른 점주가 남의 가게에 배달지역을 추가하면 403 SHOP_ACCESS_DENIED이고 배달지역은 X 1행 그대로이며 이력이 없다")
    void otherOwnerCannotAddDeliveryArea() throws Exception {
        create(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(registeredAdminDongIds()).containsExactly(adminDongXId);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("D2 가게 점주가 배달지역을 추가하면 200이고 X·Y 2행이 되며 DELIVERY_AREA CREATE 이력이 1행 남는다")
    void ownerAddsDeliveryArea() throws Exception {
        create(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(registeredAdminDongIds()).containsExactlyInAnyOrder(adminDongXId, adminDongYId);
        assertSingleChangeHistory("DELIVERY_AREA", "CREATE");
    }

    @Test
    @DisplayName("D3 다른 점주가 가게 id 없는 경로로 남의 배달지역을 삭제하면 403 SHOP_ACCESS_DENIED이고 X 행이 남으며 이력이 없다")
    void otherOwnerCannotDeleteDeliveryArea() throws Exception {
        remove(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(registeredAdminDongIds()).containsExactly(adminDongXId);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("D4 가게 점주가 배달지역을 삭제하면 200이고 X 행이 지워지며 DELIVERY_AREA DELETE 이력이 1행 남는다")
    void ownerDeletesDeliveryArea() throws Exception {
        remove(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(registeredAdminDongIds()).isEmpty();
        assertSingleChangeHistory("DELIVERY_AREA", "DELETE");
    }

    @Test
    @DisplayName("D5 다른 점주가 남의 가게에 배달지역을 일괄 추가하면 403 SHOP_ACCESS_DENIED이고 배달지역은 X 1행 그대로이며 이력이 없다")
    void otherOwnerCannotAddDeliveryAreasInBulk() throws Exception {
        bulk(BULK_CREATE_PATH, tokens.ceo(otherCeoId), adminDongYId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(registeredAdminDongIds()).containsExactly(adminDongXId);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("D6 가게 점주가 배달지역을 일괄 추가하면 200이고 추가 1건·전체 2건으로 X·Y가 되며 DELIVERY_AREA UPDATE 이력이 1행 남는다")
    void ownerAddsDeliveryAreasInBulk() throws Exception {
        bulk(BULK_CREATE_PATH, tokens.ceo(ownerCeoId), adminDongYId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.addedCount").value(1))
            .andExpect(jsonPath("$.data.totalCount").value(2));

        assertThat(registeredAdminDongIds()).containsExactlyInAnyOrder(adminDongXId, adminDongYId);
        assertSingleChangeHistory("DELIVERY_AREA", "UPDATE");
    }

    @Test
    @DisplayName("D7 다른 점주가 남의 가게 배달지역을 일괄 삭제하면 403 SHOP_ACCESS_DENIED이고 X 행이 남으며 이력이 없다")
    void otherOwnerCannotDeleteDeliveryAreasInBulk() throws Exception {
        bulk(BULK_DELETE_PATH, tokens.ceo(otherCeoId), adminDongXId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(registeredAdminDongIds()).containsExactly(adminDongXId);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("D8 가게 점주가 배달지역을 일괄 삭제하면 200이고 삭제 1건·전체 0건으로 배달지역이 비며 DELIVERY_AREA UPDATE 이력이 1행 남는다")
    void ownerDeletesDeliveryAreasInBulk() throws Exception {
        bulk(BULK_DELETE_PATH, tokens.ceo(ownerCeoId), adminDongXId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.removedCount").value(1))
            .andExpect(jsonPath("$.data.totalCount").value(0));

        assertThat(registeredAdminDongIds()).isEmpty();
        assertSingleChangeHistory("DELIVERY_AREA", "UPDATE");
    }

    private ResultActions bulk(String path, String token, long adminDongId) throws Exception {
        return mockMvc.perform(post(path, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"adminDongIds\":[" + adminDongId + "]}"));
    }

    private ResultActions create(String token) throws Exception {
        return mockMvc.perform(post(CREATE_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"adminDongId\":" + adminDongYId + "}"));
    }

    private ResultActions remove(String token) throws Exception {
        return mockMvc.perform(delete(DELETE_PATH, deliveryAreaXId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private List<Long> registeredAdminDongIds() {
        return jdbc.queryForList("SELECT admin_dong_id FROM SHOP_DELIVERY_AREA WHERE shop_id = ?", Long.class, shopId);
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
