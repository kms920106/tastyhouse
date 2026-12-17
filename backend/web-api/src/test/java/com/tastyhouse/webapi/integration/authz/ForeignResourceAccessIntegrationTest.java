package com.tastyhouse.webapi.integration.authz;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.OrderCreateBody;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ForeignResourceAccessIntegrationTest extends IntegrationTestSupport {

    private static final String ORDER_PATH = "/api/orders/v1";
    private static final String ORDER_DETAIL_PATH = "/api/orders/v1/{id}";
    private static final String PAYMENT_PATH = "/api/payments/v1";
    private static final String PAYMENT_BY_ORDER_PATH = "/api/payments/v1/order/{orderId}";
    private static final String REFUND_PATH = "/api/payments/v1/{id}/refund";
    private static final String RESERVATION_DETAIL_PATH = "/api/reservations/v1/{id}";
    private static final String RESERVATION_COMPLETE_PATH = "/api/reservations/v1/{id}/complete";
    private static final String ORDER_METHOD = "TAKEOUT";
    private static final String PAYMENT_METHOD = "CREDIT_CARD";
    private static final int PRODUCT_PRICE = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int ORDER_AMOUNT = 10_000;
    private static final int REFUND_AMOUNT = 1_000;
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);
    private static final int SLOT_CAPACITY = 10;

    private final LocalDate reservationDate = LocalDate.now().plusDays(7);

    private long ownerId;
    private long otherMemberId;
    private long ownerCouponId;
    private long pendingPaymentOrderId;
    private long unpendingPaymentOrderId;
    private long completedPaymentId;
    private long reservationId;
    private OrderCreateBody couponOrderBody;

    @BeforeEach
    void seedOwnerResources() {
        ownerId = fixtures.insertMember("foreign-owner");
        otherMemberId = fixtures.insertMember("foreign-other");
        long shopId = fixtures.insertShop("타인 자원 접근 통합 테스트 가게");
        fixtures.insertShopOrderMethod(shopId, ORDER_METHOD);
        long productId = fixtures.insertProduct(shopId, "타인 자원 테스트 상품", PRODUCT_PRICE);
        fixtures.insertProductPrice(productId, PRODUCT_PRICE);

        ownerCouponId = fixtures.insertUnusedMemberCoupon(
            ownerId, fixtures.insertAmountCoupon("소유자 쿠폰", COUPON_DISCOUNT));
        couponOrderBody = OrderCreateBody.singleProduct(
            shopId, ORDER_METHOD, productId, PRODUCT_PRICE, ownerCouponId, COUPON_DISCOUNT, 0);

        pendingPaymentOrderId = fixtures.insertPendingOrder(ownerId, shopId, "FOREIGN-PENDING-PAYMENT-ORDER", ORDER_AMOUNT);
        fixtures.insertPendingCardPayment(pendingPaymentOrderId, "foreign-pg-order-pending", ORDER_AMOUNT);

        unpendingPaymentOrderId = fixtures.insertPendingOrder(ownerId, shopId, "FOREIGN-UNPAID-ORDER", ORDER_AMOUNT);

        long completedOrderId = fixtures.insertOrder(ownerId, shopId, "FOREIGN-COMPLETED-ORDER", "COMPLETED", ORDER_AMOUNT);
        completedPaymentId = fixtures.insertCompletedTossPayment(
            completedOrderId, "foreign-payment-key", "foreign-pg-order-completed", ORDER_AMOUNT);

        fixtures.insertReservationSlot(shopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        reservationId = fixtures.insertPendingReservation(ownerId, shopId, reservationDate, RESERVATION_TIME);
    }

    @Test
    @DisplayName("A1 소유자가 자기 쿠폰으로 주문하면 200이고 주문 1건·쿠폰 사용이 반영된다")
    void ownerOrdersWithOwnCoupon() throws Exception {
        placeOrder(ownerId)
            .andExpect(status().isOk());

        assertThat(ordersUsingOwnerCoupon()).isEqualTo(1);
        assertThat(isOwnerCouponUsed()).isTrue();
    }

    @Test
    @DisplayName("A1 남의 쿠폰으로 주문하면 403 COUPON_ACCESS_DENIED이고 주문이 생기지 않으며 쿠폰은 미사용 그대로다")
    void otherMemberCannotUseOwnerCoupon() throws Exception {
        placeOrder(otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("COUPON_ACCESS_DENIED"));

        assertThat(orderCountOf(otherMemberId)).isZero();
        assertThat(ordersUsingOwnerCoupon()).isZero();
        assertThat(isOwnerCouponUsed()).isFalse();
    }

    @Test
    @DisplayName("A2 소유자가 자기 주문 상세를 조회하면 200이다")
    void ownerReadsOrderDetail() throws Exception {
        perform(get(ORDER_DETAIL_PATH, pendingPaymentOrderId), ownerId)
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A2 남의 주문 상세를 조회하면 403 ORDER_ACCESS_DENIED이다")
    void otherMemberCannotReadOrderDetail() throws Exception {
        perform(get(ORDER_DETAIL_PATH, pendingPaymentOrderId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ORDER_ACCESS_DENIED"));
    }

    @Test
    @DisplayName("A3 소유자가 자기 주문의 결제를 조회하면 200이다")
    void ownerReadsPaymentByOrder() throws Exception {
        perform(get(PAYMENT_BY_ORDER_PATH, pendingPaymentOrderId), ownerId)
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A3 남의 주문의 결제를 조회하면 403 ORDER_ACCESS_DENIED이다")
    void otherMemberCannotReadPaymentByOrder() throws Exception {
        perform(get(PAYMENT_BY_ORDER_PATH, pendingPaymentOrderId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ORDER_ACCESS_DENIED"));
    }

    @Test
    @DisplayName("A4 소유자가 결제 없는 자기 주문으로 결제를 개시하면 200이고 결제 1행이 생긴다")
    void ownerOpensPayment() throws Exception {
        openPayment(ownerId)
            .andExpect(status().isOk());

        assertThat(paymentCountOf(unpendingPaymentOrderId)).isEqualTo(1);
    }

    @Test
    @DisplayName("A4 남의 주문으로 결제를 개시하면 403 PAYMENT_ORDER_ACCESS_DENIED이고 결제 행이 생기지 않는다")
    void otherMemberCannotOpenPayment() throws Exception {
        openPayment(otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_ORDER_ACCESS_DENIED"));

        assertThat(paymentCountOf(unpendingPaymentOrderId)).isZero();
    }

    @Test
    @DisplayName("A5 소유자가 자기 완료 결제에 환불을 요청하면 200이고 환불 요청 1행이 생긴다")
    void ownerRequestsRefund() throws Exception {
        requestRefund(ownerId)
            .andExpect(status().isOk());

        assertThat(refundCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("A5 남의 결제에 환불을 요청하면 403 PAYMENT_ACCESS_DENIED이고 환불 요청 행이 생기지 않는다")
    void otherMemberCannotRequestRefund() throws Exception {
        requestRefund(otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_ACCESS_DENIED"));

        assertThat(refundCount()).isZero();
    }

    @Test
    @DisplayName("A6 소유자가 자기 예약 상세를 조회하면 200이다")
    void ownerReadsReservationDetail() throws Exception {
        perform(get(RESERVATION_DETAIL_PATH, reservationId), ownerId)
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A6 남의 예약 상세를 조회하면 403 RESERVATION_ACCESS_DENIED이다")
    void otherMemberCannotReadReservationDetail() throws Exception {
        perform(get(RESERVATION_DETAIL_PATH, reservationId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_ACCESS_DENIED"));
    }

    @Test
    @DisplayName("A7 소유자가 자기 예약 완료 화면을 조회하면 200이다")
    void ownerReadsReservationComplete() throws Exception {
        perform(get(RESERVATION_COMPLETE_PATH, reservationId), ownerId)
            .andExpect(status().isOk());
    }

    @Test
    @DisplayName("A7 남의 예약 완료 화면을 조회하면 403 RESERVATION_ACCESS_DENIED이다")
    void otherMemberCannotReadReservationComplete() throws Exception {
        perform(get(RESERVATION_COMPLETE_PATH, reservationId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_ACCESS_DENIED"));
    }

    private ResultActions placeOrder(long memberId) throws Exception {
        return perform(post(ORDER_PATH)
            .contentType(MediaType.APPLICATION_JSON)
            .content(couponOrderBody.toJson()), memberId);
    }

    private ResultActions openPayment(long memberId) throws Exception {
        String body = """
            {"orderId":%d,"paymentMethod":"%s"}""".formatted(unpendingPaymentOrderId, PAYMENT_METHOD);
        return perform(post(PAYMENT_PATH)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body), memberId);
    }

    private ResultActions requestRefund(long memberId) throws Exception {
        String body = """
            {"refundAmount":%d,"refundReason":"단순 변심"}""".formatted(REFUND_AMOUNT);
        return perform(post(REFUND_PATH, completedPaymentId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body), memberId);
    }

    private ResultActions perform(
        MockHttpServletRequestBuilder request,
        long memberId
    ) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId))));
    }

    private int orderCountOf(long memberId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ORDERS WHERE member_id = ?", Integer.class, memberId);
    }

    private int ordersUsingOwnerCoupon() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ORDERS WHERE member_coupon_id = ?", Integer.class, ownerCouponId);
    }

    private boolean isOwnerCouponUsed() {
        return jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, ownerCouponId);
    }

    private int paymentCountOf(long orderId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM PAYMENT WHERE order_id = ?", Integer.class, orderId);
    }

    private int refundCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM PAYMENT_REFUND WHERE payment_id = ?", Integer.class, completedPaymentId);
    }
}
