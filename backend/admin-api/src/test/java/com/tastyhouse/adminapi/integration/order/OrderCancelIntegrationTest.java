package com.tastyhouse.adminapi.integration.order;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.out.PgCancelFailure;
import com.tastyhouse.application.payment.port.out.PgCancelLookupResult;
import com.tastyhouse.application.payment.port.out.PgCancelLookupStatus;
import com.tastyhouse.application.payment.port.out.PgCancelResult;
import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderCancelIntegrationTest extends IntegrationTestSupport {

    private static final String STATUS_PATH = "/api/orders/v1/{id}/status";
    private static final String CANCEL_REASON = "관리자 주문 취소";
    private static final String PAID_POINT_REFUND_REASON = "결제 취소 환불";
    private static final String UNPAID_POINT_REFUND_REASON = "관리자 주문 취소 환불";
    private static final String PG_TID = "integration-cancel-payment-key";
    private static final String PG_ORDER_ID = "integration-cancel-pg-order-1";
    private static final int PRODUCT_AMOUNT = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int USED_POINT = 500;
    private static final int FINAL_AMOUNT = PRODUCT_AMOUNT - COUPON_DISCOUNT - USED_POINT;
    private static final int POINT_BALANCE_AFTER_USE = 500;
    private static final int POINT_BALANCE_AFTER_REFUND = 1_000;

    private long ownerId;
    private long shopId;
    private long memberCouponId;
    private long orderId;

    @BeforeEach
    void seedUsedBenefits() {
        ownerId = fixtures.insertMember("cancel-owner");
        shopId = fixtures.insertShop("주문 취소 통합 테스트 가게");
        long couponId = fixtures.insertAmountCoupon("취소 복원 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUsedMemberCoupon(ownerId, couponId);
        fixtures.insertPoint(ownerId, POINT_BALANCE_AFTER_USE);
        fixtures.insertPointUseHistory(ownerId, USED_POINT);
    }

    @Test
    @DisplayName("X5 관리자가 PG 결제 완료 주문을 CANCELLED로 바꾸면 200이고 PG 환불 1회·쿠폰 복원·포인트 환급·정산 완료가 모두 반영된다")
    void paidOrderCancelRestoresBenefits() throws Exception {
        seedPaidOrder();
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willReturn(new PgCancelResult(true, null, null, null));

        cancelByAdmin()
            .andExpect(status().isOk());

        verifyPgCancelRequestedOnce();
        assertPayment("CANCELLED");
        assertOrder("CANCELLED");
        assertBenefitsRestored(PAID_POINT_REFUND_REASON);
        assertCancellationSettled();
    }

    @Test
    @DisplayName("X6 관리자가 결제 행이 없는 미결제 주문을 CANCELLED로 바꾸면 200이고 PG 호출·정산 행 없이 쿠폰·포인트가 복원된다")
    void unpaidOrderCancelRestoresBenefitsWithoutPg() throws Exception {
        orderId = insertOrder("PENDING");

        cancelByAdmin()
            .andExpect(status().isOk());

        verifyPgCancelNeverCalled();
        assertOrder("CANCELLED");
        assertBenefitsRestored(UNPAID_POINT_REFUND_REASON);
        assertThat(settlements()).isEmpty();
    }

    @Test
    @DisplayName("X7 PG가 취소를 거절하면 502 ORDER_PAYMENT_CANCEL_FAILED이고 결제·주문·쿠폰·포인트는 그대로다")
    void pgRejectionLeavesOrderUntouched() throws Exception {
        seedPaidOrder();
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willReturn(new PgCancelResult(false, "NOT_CANCELABLE_PAYMENT", "취소할 수 없는 결제입니다.", PgCancelFailure.REJECTED));

        cancelByAdmin()
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.errorCode").value("ORDER_PAYMENT_CANCEL_FAILED"));

        verifyPgCancelRequestedOnce();
        assertPayment("COMPLETED");
        assertOrder("CONFIRMED");
        assertBenefitsUntouched();
    }

    @Test
    @DisplayName("X8 PG 취소 요청이 예외를 던져도 조회로 취소가 확인되면 200이고 쿠폰 복원·포인트 환급·정산 완료가 모두 반영된다")
    void pgCancelExceptionConfirmedByLookupCancelsOrder() throws Exception {
        seedPaidOrder();
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willThrow(new RuntimeException("integration cancel failure"));
        given(pgPaymentGatewayPort.lookupCancellation(any(), any(), any()))
            .willReturn(new PgCancelLookupResult(PgCancelLookupStatus.CANCELED, "CANCELED"));

        cancelByAdmin()
            .andExpect(status().isOk());

        verifyPgCancelRequestedOnce();
        verify(pgPaymentGatewayPort).lookupCancellation("TOSS", PG_ORDER_ID, PG_TID);
        assertPayment("CANCELLED");
        assertOrder("CANCELLED");
        assertBenefitsRestored(PAID_POINT_REFUND_REASON);
        assertCancellationSettled();
    }

    private void seedPaidOrder() {
        orderId = insertOrder("CONFIRMED");
        fixtures.insertCompletedTossPayment(orderId, PG_TID, PG_ORDER_ID, FINAL_AMOUNT);
    }

    private long insertOrder(String orderStatus) {
        return fixtures.insertDiscountedOrder(
            ownerId, shopId, "INTEGRATION-CANCEL-1", orderStatus,
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, USED_POINT
        );
    }

    private ResultActions cancelByAdmin() throws Exception {
        return mockMvc.perform(patch(STATUS_PATH, orderId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.superAdmin(fixtures.seedAccountId())))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"status":"CANCELLED"}
                """));
    }

    private void assertBenefitsRestored(String refundReason) {
        assertThat(couponUsed()).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE_AFTER_REFUND);
        List<Map<String, Object>> refunds = refundHistories();
        assertThat(refunds).hasSize(1);
        assertThat(refunds.get(0)).containsEntry("point_amount", USED_POINT).containsEntry("reason", refundReason);
    }

    private void assertBenefitsUntouched() {
        assertThat(couponUsed()).isTrue();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE_AFTER_USE);
        assertThat(refundHistories()).isEmpty();
        assertThat(settlements()).isEmpty();
    }

    private void assertCancellationSettled() {
        List<Map<String, Object>> settlements = settlements();
        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0))
            .containsEntry("settlement_type", "CANCELLATION")
            .containsEntry("status", "COMPLETED");
        assertThat(settlements.get(0).get("settled_at")).isNotNull();
    }

    private void verifyPgCancelRequestedOnce() {
        verify(pgPaymentGatewayPort, times(1)).cancelPayment(any(), any(), any(), anyInt());
        verify(pgPaymentGatewayPort).cancelPayment(eq("TOSS"), eq(PG_TID), eq(CANCEL_REASON), anyInt());
    }

    private void verifyPgCancelNeverCalled() {
        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any(), anyInt());
    }

    private void assertPayment(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE order_id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private void assertOrder(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private Boolean couponUsed() {
        return jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId);
    }

    private Integer pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, ownerId);
    }

    private List<Map<String, Object>> refundHistories() {
        return jdbc.queryForList(
            "SELECT point_amount, reason FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'REFUND'", ownerId);
    }

    private List<Map<String, Object>> settlements() {
        return jdbc.queryForList("SELECT settlement_type, status, settled_at FROM PAYMENT_BENEFIT_SETTLEMENT");
    }
}
