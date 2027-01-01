package com.tastyhouse.ceoapi.integration.product;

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

class ProductPriceAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String PRICES_PATH = "/api/products/v1/{id}/prices";
    private static final String PRODUCT_PATH = "/api/products/v1/{id}";
    private static final String OPTION_PATH = "/api/products/v1/options/{id}";
    private static final String PRODUCT_NAME = "인가 통합 테스트 메뉴 A";
    private static final String RENAMED_PRODUCT_NAME = "인가 통합 테스트 메뉴 A 개명";
    private static final String OPTION_NAME = "인가 통합 테스트 옵션 A";
    private static final int SEEDED_PRICE = 10000;
    private static final int SEEDED_ADDITIONAL_PRICE = 500;

    private long ownerCeoId;
    private long otherCeoId;
    private long ownerShopId;
    private long otherShopId;
    private long productId;
    private long priceId;
    private long optionId;

    @BeforeEach
    void seedProducts() {
        ownerCeoId = fixtures.insertCeo("product-authz-ceo-a");
        otherCeoId = fixtures.insertCeo("product-authz-ceo-b");
        ownerShopId = fixtures.insertShop(ownerCeoId, "메뉴 인가 통합 테스트 가게 A");
        otherShopId = fixtures.insertShop(otherCeoId, "메뉴 인가 통합 테스트 가게 B");
        productId = fixtures.insertProduct(ownerShopId, PRODUCT_NAME, SEEDED_PRICE);
        priceId = fixtures.insertProductPrice(productId, SEEDED_PRICE);
        long optionGroupId = fixtures.insertProductOptionGroup(productId, "인가 통합 테스트 옵션 묶음 A");
        fixtures.insertProductOptionGroupLink(productId, optionGroupId);
        optionId = fixtures.insertProductOption(optionGroupId, OPTION_NAME, SEEDED_ADDITIONAL_PRICE);
    }

    @Test
    @DisplayName("P1 다른 점주가 자기 가게 id로 남의 메뉴 가격을 0원으로 교체하면 404 PRODUCT_NOT_FOUND이고 가격 행과 정가가 그대로다")
    void otherOwnerCannotReplaceForeignProductPrices() throws Exception {
        send(PRICES_PATH, productId, tokens.ceo(otherCeoId), pricesBody(otherShopId, 0))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_NOT_FOUND"));

        assertPricesUnchanged();
    }

    @Test
    @DisplayName("P2 가게 점주가 자기 메뉴 가격을 12,000원으로 교체하면 200이고 가격 행과 정가가 12,000원이 된다")
    void ownerReplacesProductPrices() throws Exception {
        send(PRICES_PATH, productId, tokens.ceo(ownerCeoId), pricesBody(ownerShopId, 12000))
            .andExpect(status().isOk());

        assertThat(deliveryPrices()).containsExactly(12000);
        assertThat(originalPrice()).isEqualTo(12000);
    }

    @Test
    @DisplayName("P3 다른 점주가 자기 가게 id로 남의 메뉴 이름을 바꾸면 404 PRODUCT_NOT_FOUND이고 메뉴가 그대로다")
    void otherOwnerCannotUpdateForeignProduct() throws Exception {
        send(PRODUCT_PATH, productId, tokens.ceo(otherCeoId), productBody(otherShopId, 1))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(productName()).isEqualTo(PRODUCT_NAME);
        assertThat(originalPrice()).isEqualTo(SEEDED_PRICE);
        assertThat(jdbc.queryForObject("SELECT shop_id FROM PRODUCT WHERE id = ?", Long.class, productId))
            .isEqualTo(ownerShopId);
    }

    @Test
    @DisplayName("P4 가게 점주가 자기 메뉴 이름을 바꾸면 200이고 이름이 바뀌며, 함께 보낸 정가 1원은 무시된다")
    void ownerUpdatesProduct() throws Exception {
        send(PRODUCT_PATH, productId, tokens.ceo(ownerCeoId), productBody(ownerShopId, 1))
            .andExpect(status().isOk());

        assertThat(productName()).isEqualTo(RENAMED_PRODUCT_NAME);
        assertThat(originalPrice()).isEqualTo(SEEDED_PRICE);
    }

    @Test
    @DisplayName("P5 다른 점주가 자기 가게 id로 남의 옵션 추가금을 0원으로 바꾸면 404 PRODUCT_OPTION_NOT_FOUND이고 옵션이 그대로다")
    void otherOwnerCannotUpdateForeignOption() throws Exception {
        send(OPTION_PATH, optionId, tokens.ceo(otherCeoId), optionBody(otherShopId, 0))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_OPTION_NOT_FOUND"));

        assertThat(additionalPrice()).isEqualTo(SEEDED_ADDITIONAL_PRICE);
    }

    @Test
    @DisplayName("P6 가게 점주가 자기 옵션 추가금을 0원으로 바꾸면 200이고 추가금이 0원이 된다")
    void ownerUpdatesOption() throws Exception {
        send(OPTION_PATH, optionId, tokens.ceo(ownerCeoId), optionBody(ownerShopId, 0))
            .andExpect(status().isOk());

        assertThat(additionalPrice()).isZero();
    }

    @Test
    @DisplayName("P7 다른 점주가 남의 가게 id를 본문에 직접 실어 메뉴 가격을 교체하면 403 SHOP_ACCESS_DENIED이고 가격 행과 정가가 그대로다")
    void otherOwnerCannotUseForeignShopIdForPrices() throws Exception {
        send(PRICES_PATH, productId, tokens.ceo(otherCeoId), pricesBody(ownerShopId, 0))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertPricesUnchanged();
    }

    @Test
    @DisplayName("P8 다른 점주가 남의 가게 id를 본문에 직접 실어 남의 메뉴 이름을 바꾸면 403 SHOP_ACCESS_DENIED이고 메뉴가 그대로다(허용 대조 P4)")
    void otherOwnerCannotUseForeignShopIdForProductUpdate() throws Exception {
        send(PRODUCT_PATH, productId, tokens.ceo(otherCeoId), productBody(ownerShopId, 1))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(productName()).isEqualTo(PRODUCT_NAME);
        assertThat(originalPrice()).isEqualTo(SEEDED_PRICE);
    }

    @Test
    @DisplayName("P9 다른 점주가 남의 가게 id를 본문에 직접 실어 남의 옵션 추가금을 바꾸면 403 SHOP_ACCESS_DENIED이고 옵션이 그대로다(허용 대조 P6)")
    void otherOwnerCannotUseForeignShopIdForOptionUpdate() throws Exception {
        send(OPTION_PATH, optionId, tokens.ceo(otherCeoId), optionBody(ownerShopId, 0))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(additionalPrice()).isEqualTo(SEEDED_ADDITIONAL_PRICE);
    }

    private ResultActions send(String path, long targetId, String token, String body) throws Exception {
        return mockMvc.perform(put(path, targetId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private String pricesBody(long shopId, int deliveryPrice) {
        return "{\"shopId\":" + shopId + ",\"prices\":[{\"priceName\":\"기본\",\"deliveryPrice\":" + deliveryPrice
            + ",\"sort\":0}]}";
    }

    private String productBody(long shopId, int originalPrice) {
        return "{\"shopId\":" + shopId + ",\"name\":\"" + RENAMED_PRODUCT_NAME + "\",\"originalPrice\":" + originalPrice + "}";
    }

    private String optionBody(long shopId, int additionalPrice) {
        return "{\"shopId\":" + shopId + ",\"name\":\"" + OPTION_NAME + "\",\"additionalPrice\":" + additionalPrice + "}";
    }

    private void assertPricesUnchanged() {
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, delivery_price FROM PRODUCT_PRICE WHERE product_id = ?", productId);
        assertThat(rows).hasSize(1);
        assertThat(((Number) rows.get(0).get("id")).longValue()).isEqualTo(priceId);
        assertThat(((Number) rows.get(0).get("delivery_price")).intValue()).isEqualTo(SEEDED_PRICE);
        assertThat(originalPrice()).isEqualTo(SEEDED_PRICE);
    }

    private List<Integer> deliveryPrices() {
        return jdbc.queryForList(
            "SELECT delivery_price FROM PRODUCT_PRICE WHERE product_id = ? ORDER BY sort", Integer.class, productId);
    }

    private String productName() {
        return jdbc.queryForObject("SELECT name FROM PRODUCT WHERE id = ?", String.class, productId);
    }

    private int originalPrice() {
        return jdbc.queryForObject("SELECT original_price FROM PRODUCT WHERE id = ?", Integer.class, productId);
    }

    private int additionalPrice() {
        return jdbc.queryForObject("SELECT additional_price FROM PRODUCT_OPTION WHERE id = ?", Integer.class, optionId);
    }
}
