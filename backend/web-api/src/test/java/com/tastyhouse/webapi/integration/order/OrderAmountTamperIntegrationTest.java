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

class OrderAmountTamperIntegrationTest extends IntegrationTestSupport {

    private static final String ORDER_PATH = "/api/orders/v1";
    private static final String ORDER_METHOD = "TAKEOUT";
    private static final int PRODUCT_PRICE = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int USE_POINT = 500;
    private static final int POINT_BALANCE = 1_000;
    private static final int TAMPER_DELTA = 1_000;
    private static final int TAMPERED_CUP_DEPOSIT = 300;

    private long memberId;
    private long memberCouponId;
    private OrderCreateBody validBody;

    @BeforeEach
    void seedOrderableShop() {
        memberId = fixtures.insertMember("tamper-member");
        long shopId = fixtures.insertShop("금액 위변조 통합 테스트 가게");
        fixtures.insertShopOrderMethod(shopId, ORDER_METHOD);
        long productId = fixtures.insertProduct(shopId, "위변조 테스트 상품", PRODUCT_PRICE);
        fixtures.insertProductPrice(productId, PRODUCT_PRICE);
        memberCouponId = fixtures.insertUnusedMemberCoupon(memberId, fixtures.insertAmountCoupon("위변조 쿠폰", COUPON_DISCOUNT));
        fixtures.insertPoint(memberId, POINT_BALANCE);
        validBody = OrderCreateBody.singleProduct(
            shopId, ORDER_METHOD, productId, PRODUCT_PRICE, memberCouponId, COUPON_DISCOUNT, USE_POINT);
    }

    @Test
    @DisplayName("M0 위변조 없는 정상 요청은 200이고 주문 1건·쿠폰 사용·포인트 차감이 반영된다")
    void validRequestIsAccepted() throws Exception {
        placeOrder(validBody)
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
        assertThat(isCouponUsed()).isTrue();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE - USE_POINT);
    }

    @Test
    @DisplayName("M1 상품 합계액을 1,000원 올려 보내면 400 ORDER_PRODUCT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedProductAmountIsRejected() throws Exception {
        assertRejected(validBody.withTotalProductAmount(validBody.totalProductAmount() + TAMPER_DELTA),
            "ORDER_PRODUCT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M2 상품 할인액을 1,000원 올려 보내면 400 ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedProductDiscountIsRejected() throws Exception {
        assertRejected(validBody.withProductDiscountAmount(validBody.productDiscountAmount() + TAMPER_DELTA),
            "ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M3 쿠폰 할인액을 1,000원 올려 보내면 400 ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedCouponDiscountIsRejected() throws Exception {
        assertRejected(validBody.withCouponDiscountAmount(validBody.couponDiscountAmount() + TAMPER_DELTA),
            "ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M4 총 할인액을 1,000원 올려 보내면 400 ORDER_TOTAL_DISCOUNT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedTotalDiscountIsRejected() throws Exception {
        assertRejected(validBody.withTotalDiscountAmount(validBody.totalDiscountAmount() + TAMPER_DELTA),
            "ORDER_TOTAL_DISCOUNT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M5 포장 주문에 배달팁 1원을 실어 보내면 400 ORDER_DELIVERY_TIP_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedDeliveryTipIsRejected() throws Exception {
        assertRejected(validBody.withDeliveryTipAmount(1), "ORDER_DELIVERY_TIP_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M6 옵션 없는 주문에 컵 보증금 300원을 실어 보내면 400 ORDER_CUP_DEPOSIT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedCupDepositIsRejected() throws Exception {
        assertRejected(validBody.withCupDepositAmount(TAMPERED_CUP_DEPOSIT), "ORDER_CUP_DEPOSIT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M7 최종 결제액을 1,000원 낮춰 보내면 400 ORDER_FINAL_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedFinalAmountIsRejected() throws Exception {
        assertRejected(validBody.withFinalAmount(validBody.finalAmount() - TAMPER_DELTA), "ORDER_FINAL_AMOUNT_MISMATCH");
    }

    private void assertRejected(OrderCreateBody tamperedBody, String expectedErrorCode) throws Exception {
        placeOrder(tamperedBody)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value(expectedErrorCode));

        assertThat(orderCount()).isZero();
        assertThat(isCouponUsed()).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE);
        assertThat(pointHistoryCount()).isZero();
    }

    private ResultActions placeOrder(OrderCreateBody body) throws Exception {
        return mockMvc.perform(post(ORDER_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body.toJson()));
    }

    private int orderCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ORDERS", Integer.class);
    }

    private int pointHistoryCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM POINT_HISTORY", Integer.class);
    }

    private boolean isCouponUsed() {
        return jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId);
    }

    private int pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }
}
