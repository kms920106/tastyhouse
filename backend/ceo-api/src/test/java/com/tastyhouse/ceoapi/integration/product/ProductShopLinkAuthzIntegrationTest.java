package com.tastyhouse.ceoapi.integration.product;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductShopLinkAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String LINK_PATH = "/api/products/v1/{id}/shops/{targetShopId}";
    private static final String REPLACE_PATH = "/api/products/v1/{id}/shops";

    private long ownerCeoId;
    private long otherCeoId;
    private long ownerShopId;
    private long ownerSecondShopId;
    private long otherShopId;
    private long ownerCategoryId;
    private long ownerSecondCategoryId;
    private long otherCategoryId;
    private long ownerProductId;
    private long otherProductId;

    @BeforeEach
    void seedProductsAndLinks() {
        ownerCeoId = fixtures.insertCeo("shop-link-authz-ceo-a");
        otherCeoId = fixtures.insertCeo("shop-link-authz-ceo-b");
        ownerShopId = fixtures.insertShop(ownerCeoId, "메뉴 연결 인가 테스트 가게 A1");
        ownerSecondShopId = fixtures.insertShop(ownerCeoId, "메뉴 연결 인가 테스트 가게 A2");
        otherShopId = fixtures.insertShop(otherCeoId, "메뉴 연결 인가 테스트 가게 B");
        ownerCategoryId = fixtures.insertProductCategory(ownerShopId, "A1 메뉴그룹");
        ownerSecondCategoryId = fixtures.insertProductCategory(ownerSecondShopId, "A2 메뉴그룹");
        otherCategoryId = fixtures.insertProductCategory(otherShopId, "B 메뉴그룹");

        ownerProductId = fixtures.insertProduct(ownerShopId, "A 가게 인기 메뉴", 10000);
        fixtures.insertProductShopLink(ownerProductId, ownerShopId, ownerCategoryId);

        long ownerSecondShopProductId = fixtures.insertProduct(ownerSecondShopId, "A2 가게 기본 메뉴", 9000);
        fixtures.insertProductShopLink(ownerSecondShopProductId, ownerSecondShopId, ownerSecondCategoryId);

        otherProductId = fixtures.insertProduct(otherShopId, "B 가게 메뉴", 8000);
        fixtures.insertProductShopLink(otherProductId, otherShopId, otherCategoryId);
    }

    @Test
    @DisplayName("L1 다른 점주가 남의 메뉴를 자기 가게 메뉴판에 연결하면 404 PRODUCT_NOT_FOUND이고 연결 행이 생기지 않는다")
    void otherOwnerCannotLinkForeignProductToOwnShop() throws Exception {
        mockMvc.perform(post(LINK_PATH, ownerProductId, otherShopId)
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(otherCeoId)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(linkBody(otherCategoryId)))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(linkCount(ownerProductId, otherShopId)).isZero();
        assertThat(linkedShopIds(ownerProductId)).containsExactly(ownerShopId);
    }

    @Test
    @DisplayName("L2 다른 점주가 남의 메뉴 연결 목록을 자기 가게로 교체하면 404 PRODUCT_NOT_FOUND이고 기존 연결 2행이 그대로다")
    void otherOwnerCannotReplaceForeignProductLinks() throws Exception {
        fixtures.insertProductShopLink(ownerProductId, ownerSecondShopId, ownerSecondCategoryId);

        replace(ownerProductId, tokens.ceo(otherCeoId), replaceBody(otherShopId, otherShopId, otherCategoryId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(linkedShopIds(ownerProductId)).containsExactlyInAnyOrder(ownerShopId, ownerSecondShopId);
    }

    @Test
    @DisplayName("L3 다른 점주가 자기 메뉴를 남의 가게 메뉴판에 연결하면 403 SHOP_ACCESS_DENIED이고 연결 행이 생기지 않는다")
    void otherOwnerCannotLinkToForeignShop() throws Exception {
        mockMvc.perform(post(LINK_PATH, otherProductId, ownerShopId)
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(otherCeoId)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(linkBody(ownerCategoryId)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(linkCount(otherProductId, ownerShopId)).isZero();
    }

    @Test
    @DisplayName("L4 메뉴 주인 점주가 자기 메뉴를 자기 두 번째 가게 메뉴판에 연결하면 200이고 연결 1행이 생긴다(허용 대조 L1·L3)")
    void ownerLinksOwnProductToOwnSecondShop() throws Exception {
        mockMvc.perform(post(LINK_PATH, ownerProductId, ownerSecondShopId)
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(ownerCeoId)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(linkBody(ownerSecondCategoryId)))
            .andExpect(status().isOk());

        assertThat(linkCount(ownerProductId, ownerSecondShopId)).isEqualTo(1);
    }

    @Test
    @DisplayName("L5 메뉴 주인 점주가 연결 목록을 첫 가게만 남기도록 교체하면 200이고 두 번째 가게 연결이 지워진다(허용 대조 L2)")
    void ownerReplacesOwnProductLinks() throws Exception {
        fixtures.insertProductShopLink(ownerProductId, ownerSecondShopId, ownerSecondCategoryId);

        replace(ownerProductId, tokens.ceo(ownerCeoId), replaceBody(ownerShopId, ownerShopId, ownerCategoryId))
            .andExpect(status().isOk());

        assertThat(linkedShopIds(ownerProductId)).containsExactly(ownerShopId);
    }

    private ResultActions replace(long productId, String token, String body) throws Exception {
        return mockMvc.perform(put(REPLACE_PATH, productId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private String linkBody(long productCategoryId) {
        return "{\"productCategoryId\":" + productCategoryId + "}";
    }

    private String replaceBody(long contextShopId, long linkShopId, long productCategoryId) {
        return "{\"shopId\":" + contextShopId + ",\"links\":[{\"shopId\":" + linkShopId
            + ",\"productCategoryId\":" + productCategoryId + "}]}";
    }

    private long linkCount(long productId, long shopId) {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM PRODUCT_SHOP_LINK WHERE product_id = ? AND shop_id = ?",
            Long.class, productId, shopId
        );
    }

    private List<Long> linkedShopIds(long productId) {
        return jdbc.queryForList(
            "SELECT shop_id FROM PRODUCT_SHOP_LINK WHERE product_id = ? ORDER BY shop_id",
            Long.class, productId
        );
    }
}
