package com.tastyhouse.webapi.integration.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.OrderCreateBody;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderBasePriceIntegrationTest extends IntegrationTestSupport {

    private static final String ORDER_PATH = "/api/orders/v1";
    private static final String ORDER_METHOD = "TAKEOUT";
    private static final int BASE_PRICE = 10_000;
    private static final int DRIFTED_ORIGINAL_PRICE = 15_000;

    private long memberId;
    private long shopId;
    private long productId;

    @BeforeEach
    void seedProductWithDriftedOriginalPrice() {
        memberId = fixtures.insertMember("base-price-member");
        shopId = fixtures.insertShop("기본 가격 행 주문 테스트 가게");
        fixtures.insertShopOrderMethod(shopId, ORDER_METHOD);
        productId = fixtures.insertProduct(shopId, "기본 가격 행 메뉴", DRIFTED_ORIGINAL_PRICE);
        fixtures.insertProductPrice(productId, BASE_PRICE);
    }

    @Test
    @DisplayName("G1 메뉴 등록이 만드는 모양의 기본 가격 행(가격명 없음, sort 0)만 있으면 그 배달가로 결제되고 어긋난 정가는 쓰이지 않는다")
    void orderUsesBasePriceRow() throws Exception {
        placeOrder(productId, BASE_PRICE).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT total_product_amount FROM ORDERS WHERE member_id = ?", Integer.class, memberId))
            .isEqualTo(BASE_PRICE);
    }

    @Test
    @DisplayName("G2 대조: 어긋난 정가로 주문하면 400 ORDER_PRODUCT_AMOUNT_MISMATCH이고 주문이 없다")
    void orderWithDriftedOriginalPriceIsRejected() throws Exception {
        placeOrder(productId, DRIFTED_ORIGINAL_PRICE)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_PRODUCT_AMOUNT_MISMATCH"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ORDERS WHERE member_id = ?", Integer.class, memberId)).isZero();
    }

    @Test
    @DisplayName("G3 가격 행이 없는 메뉴를 정가로 주문하면 404 PRODUCT_PRICE_NOT_FOUND이고 주문과 주문 상품이 없다")
    void orderWithoutPriceRowIsRejected() throws Exception {
        long productWithoutPriceId = fixtures.insertProduct(shopId, "가격 행 없는 메뉴", DRIFTED_ORIGINAL_PRICE);

        placeOrder(productWithoutPriceId, DRIFTED_ORIGINAL_PRICE)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_PRICE_NOT_FOUND"));

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ORDERS WHERE member_id = ?", Integer.class, memberId)).isZero();
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM ORDER_PRODUCT WHERE product_id = ?", Integer.class, productWithoutPriceId)).isZero();
    }

    private ResultActions placeOrder(long orderedProductId, int productPrice) throws Exception {
        OrderCreateBody body =
            OrderCreateBody.singleProduct(shopId, ORDER_METHOD, orderedProductId, productPrice, null, 0, 0);
        return mockMvc.perform(post(ORDER_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body.toJson()));
    }
}
