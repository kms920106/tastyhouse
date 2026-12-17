package com.tastyhouse.webapi.integration.payment;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.out.PgCancelResult;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentCancelIntegrationTest extends IntegrationTestSupport {

    private static final String CANCEL_PATH = "/api/payments/v1/{id}/cancel";
    private static final String CANCEL_REASON = "고객 단순 변심";
    private static final String POINT_REFUND_REASON = "결제 취소 환불";
    private static final String PG_TID = "integration-cancel-payment-key";
    private static final String PG_ORDER_ID = "integration-cancel-pg-order-1";
    private static final int PRODUCT_AMOUNT = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int USED_POINT = 500;
    private static final int FINAL_AMOUNT = PRODUCT_AMOUNT - COUPON_DISCOUNT - USED_POINT;
    private static final int POINT_BALANCE_AFTER_USE = 500;
    private static final int POINT_BALANCE_AFTER_REFUND = 1_000;

    private long ownerId;
    private long otherMemberId;
    private long shopId;
    private long memberCouponId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedUsedBenefits() {
        ownerId = fixtures.insertMember("cancel-owner");
        otherMemberId = fixtures.insertMember("cancel-other");
        shopId = fixtures.insertShop("주문 취소 통합 테스트 가게");
        long couponId = fixtures.insertAmountCoupon("취소 복원 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUsedMemberCoupon(ownerId, couponId);
        fixtures.insertPoint(ownerId, POINT_BALANCE_AFTER_USE);
        fixtures.insertPointUseHistory(ownerId, USED_POINT);
    }

    @Test
    @DisplayName("X1 PG 결제 완료 건을 취소하면 200 SUCCESS이고 PG 환불 1회·쿠폰 복원·포인트 환급·정산 완료가 모두 반영된다")
    void pgPaymentCancelRestoresBenefits() throws Exception {
        seedCompletedPgPayment();
        stubPgCancelled();

        cancel(ownerId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("SUCCESS"));

        verifyPgCancelRequestedOnce();
        assertPayment("CANCELLED");
        assertOrder("CANCELLED");
        assertBenefitsRestored(POINT_REFUND_REASON);
        assertCancellationSettled();
    }

    @Test
    @DisplayName("X2 현장결제 대기 건을 취소하면 200 SUCCESS이고 PG 호출 없이 쿠폰·포인트가 복원된다")
    void onSitePaymentCancelRestoresBenefitsWithoutPg() throws Exception {
        seedPendingOnSitePayment();

        cancel(ownerId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("SUCCESS"));

        verifyPgCancelNeverCalled();
        assertPayment("CANCELLED");
        assertOrder("CANCELLED");
        assertBenefitsRestored(POINT_REFUND_REASON);
        assertCancellationSettled();
    }

    @Test
    @DisplayName("X3 남의 결제를 취소하려 하면 403 PAYMENT_ACCESS_DENIED이고 PG를 호출하지 않으며 DB는 그대로다")
    void otherMemberIsDenied() throws Exception {
        seedCompletedPgPayment();
        stubPgCancelled();

        cancel(otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_ACCESS_DENIED"));

        verifyPgCancelNeverCalled();
        assertPayment("COMPLETED");
        assertOrder("CONFIRMED");
        assertBenefitsUntouched();
    }

    @Test
    @DisplayName("X4 취소 완료 후 같은 결제를 다시 취소하면 200 ALREADY_CANCELLED이고 PG 재호출과 이중 환급이 없다")
    void repeatedCancelDoesNotRefundTwice() throws Exception {
        seedCompletedPgPayment();
        stubPgCancelled();
        cancel(ownerId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("SUCCESS"));

        cancel(ownerId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("ALREADY_CANCELLED"));

        verifyPgCancelRequestedOnce();
        assertPayment("CANCELLED");
        assertOrder("CANCELLED");
        assertBenefitsRestored(POINT_REFUND_REASON);
        assertCancellationSettled();
    }

    private void seedCompletedPgPayment() {
        orderId = insertOrder("CONFIRMED");
        paymentId = fixtures.insertCompletedTossPayment(orderId, PG_TID, PG_ORDER_ID, FINAL_AMOUNT);
    }

    private void seedPendingOnSitePayment() {
        orderId = insertOrder("PENDING");
        paymentId = fixtures.insertPendingOnSitePayment(orderId, PG_ORDER_ID, FINAL_AMOUNT);
    }

    private long insertOrder(String orderStatus) {
        return fixtures.insertDiscountedOrder(
            ownerId, shopId, "INTEGRATION-CANCEL-1", orderStatus,
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, USED_POINT
        );
    }

    private ResultActions cancel(long memberId) throws Exception {
        String body = """
            {"cancelReason":"%s"}
            """.formatted(CANCEL_REASON);
        return mockMvc.perform(post(CANCEL_PATH, paymentId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void stubPgCancelled() {
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any()))
            .willReturn(new PgCancelResult(true, null, null, null));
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
        verify(pgPaymentGatewayPort, times(1)).cancelPayment(any(), any(), any());
        verify(pgPaymentGatewayPort).cancelPayment(eq("TOSS"), eq(PG_TID), eq(CANCEL_REASON));
    }

    private void verifyPgCancelNeverCalled() {
        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any());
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
