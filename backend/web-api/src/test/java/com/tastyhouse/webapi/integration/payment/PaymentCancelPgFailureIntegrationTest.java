package com.tastyhouse.webapi.integration.payment;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.out.PgCancelFailure;
import com.tastyhouse.application.payment.port.out.PgCancelLookupResult;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.PgCancelLookupResults;
import com.tastyhouse.webapi.integration.support.PgCancelResults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class PaymentCancelPgFailureIntegrationTest extends IntegrationTestSupport {

    private static final String CANCEL_PATH = "/api/payments/v1/{id}/cancel";
    private static final String CANCEL_REASON = "고객 단순 변심";
    private static final String POINT_REFUND_REASON = "결제 취소 환불";
    private static final String PG_TID = "integration-pg-failure-payment-key";
    private static final String PG_ORDER_ID = "integration-pg-failure-pg-order-1";
    private static final String ORDER_NUMBER = "INTEGRATION-PG-FAILURE-1";
    private static final String PG_CANCEL_NOT_FOUND_MARKER = "PG_CANCEL_NOT_FOUND";
    private static final String PG_CANCEL_UNKNOWN_MARKER = "PG_CANCEL_UNKNOWN";
    private static final String PG_DB_MISMATCH_MARKER = "PG_DB_MISMATCH";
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
    private long paymentId;

    @BeforeEach
    void seedUsedBenefits() {
        ownerId = fixtures.insertMember("pg-failure-owner");
        shopId = fixtures.insertShop("PG 취소 실패 통합 테스트 가게");
        memberCouponId = fixtures.insertUsedBenefits(
            ownerId, "PG 취소 실패 쿠폰", COUPON_DISCOUNT, USED_POINT, POINT_BALANCE_AFTER_USE
        );
    }

    @Test
    @DisplayName("C1 PG가 취소를 거절하면 조회 없이 200 CANCEL_FAILED이고 결제·주문·쿠폰·포인트·정산이 그대로다")
    void rejectedCancelLeavesEverythingUntouched() throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(PgCancelFailure.REJECTED, PgCancelResults.NOT_CANCELABLE_PAYMENT);

        cancel()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("CANCEL_FAILED"));

        verifyPgCalls(1, 0);
        assertUntouched();
    }

    @Test
    @DisplayName("C2 PG에 결제가 없다고 하면 조회 없이 200 CANCEL_FAILED이고 PG_CANCEL_NOT_FOUND가 1회 남으며 DB는 그대로다")
    void notFoundCancelLogsMarker(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(PgCancelFailure.NOT_FOUND, PgCancelResults.NOT_FOUND_PAYMENT);

        String cancelOutput = cancelCapturing(output, "CANCEL_FAILED");

        verifyPgCalls(1, 0);
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_NOT_FOUND_MARKER)).isEqualTo(1);
        assertUntouched();
    }

    @ParameterizedTest
    @EnumSource(value = PgCancelFailure.class, names = {"ALREADY_CANCELED", "UNKNOWN"})
    @DisplayName("C3 이미 취소됨·결과 불명이어도 조회로 전액 취소가 확인되면 200 SUCCESS이고 재취소 없이 쿠폰 복원·포인트 환급·정산 완료가 반영된다")
    void lookupCanceledAppliesCancellation(PgCancelFailure failure, CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(failure, errorCodeOf(failure));
        stubLookup(PgCancelLookupResults.canceled());

        String cancelOutput = cancelCapturing(output, "SUCCESS");

        verifyPgCalls(1, 1);
        verify(pgPaymentGatewayPort).lookupCancellation("TOSS", PG_ORDER_ID, PG_TID);
        assertCancelled();
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isZero();
        assertThat(countOccurrences(cancelOutput, PG_DB_MISMATCH_MARKER)).isZero();
    }

    @ParameterizedTest
    @MethodSource("unconfirmedLookups")
    @DisplayName("C4 이미 취소됨·결과 불명 후 조회가 전액 취소를 확인하지 못하면 200 CANCEL_FAILED이고 재취소 없이 PG_CANCEL_UNKNOWN 1회·DB 그대로다")
    void unconfirmedLookupFailsWithoutRecancel(
        PgCancelFailure failure,
        PgCancelLookupResult lookup,
        CapturedOutput output
    ) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(failure, errorCodeOf(failure));
        stubLookup(lookup);

        String cancelOutput = cancelCapturing(output, "CANCEL_FAILED");

        verifyPgCalls(1, 1);
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isEqualTo(1);
        assertUntouched();
    }

    @Test
    @DisplayName("C5 결과 불명 후 조회가 예외를 던지면 200 CANCEL_FAILED이고 PG_CANCEL_UNKNOWN 1회·DB 그대로다")
    void lookupExceptionFails(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(PgCancelFailure.UNKNOWN, PgCancelResults.PG_SERVER_ERROR);
        given(pgPaymentGatewayPort.lookupCancellation(any(), any(), any()))
            .willThrow(new RuntimeException("integration lookup failure"));

        String cancelOutput = cancelCapturing(output, "CANCEL_FAILED");

        verifyPgCalls(1, 1);
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isEqualTo(1);
        assertUntouched();
    }

    @Test
    @DisplayName("C6 PG 취소 요청이 예외를 던지면 결과 불명으로 보고 조회하며, 취소를 확인하지 못하면 200 CANCEL_FAILED이고 PG_CANCEL_UNKNOWN 1회·DB 그대로다")
    void cancelExceptionUnconfirmedByLookupFails(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willThrow(new RuntimeException("integration cancel failure"));
        stubLookup(PgCancelLookupResults.notCanceled());

        String cancelOutput = cancelCapturing(output, "CANCEL_FAILED");

        verifyPgCalls(1, 1);
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isEqualTo(1);
        assertUntouched();
    }

    @Test
    @DisplayName("C6 PG 취소 요청이 예외를 던져도 조회로 전액 취소가 확인되면 200 SUCCESS이고 쿠폰 복원·포인트 환급·정산 완료가 반영된다")
    void cancelExceptionConfirmedByLookupAppliesCancellation(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willThrow(new RuntimeException("integration cancel failure"));
        stubLookup(PgCancelLookupResults.canceled());

        String cancelOutput = cancelCapturing(output, "SUCCESS");

        verifyPgCalls(1, 1);
        verify(pgPaymentGatewayPort).lookupCancellation("TOSS", PG_ORDER_ID, PG_TID);
        assertCancelled();
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isZero();
        assertThat(countOccurrences(cancelOutput, PG_DB_MISMATCH_MARKER)).isZero();
    }

    @Test
    @DisplayName("C7 다른 취소 요청이 처리 중이라는 거절 후 조회가 미취소면 409 PAYMENT_CANCEL_UNCONFIRMED이고 PG_CANCEL_UNKNOWN 없이 DB는 그대로다")
    void concurrentRequestWithoutCancelIsUnconfirmed(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(PgCancelFailure.CONCURRENT_REQUEST, PgCancelResults.FORBIDDEN_CONSECUTIVE_REQUEST);
        stubLookup(PgCancelLookupResults.notCanceled());

        int outputBeforeCancel = output.getAll().length();
        cancel()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_CANCEL_UNCONFIRMED"));
        String cancelOutput = output.getAll().substring(outputBeforeCancel);

        verifyPgCalls(1, 1);
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isZero();
        assertUntouched();
    }

    @Test
    @DisplayName("C7 대조 다른 취소 요청이 처리 중이라는 거절 후 조회로 전액 취소가 확인되면 200 SUCCESS이고 취소가 반영된다")
    void concurrentRequestWithCancelIsApplied() throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(PgCancelFailure.CONCURRENT_REQUEST, PgCancelResults.FORBIDDEN_CONSECUTIVE_REQUEST);
        stubLookup(PgCancelLookupResults.canceled());

        cancel()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("SUCCESS"));

        verifyPgCalls(1, 1);
        assertCancelled();
    }

    @Test
    @DisplayName("C8 PG 주문번호가 없는 결제는 결과 불명이어도 조회하지 않고 200 CANCEL_FAILED이며 PG_CANCEL_UNKNOWN 1회·DB 그대로다")
    void missingPgOrderIdSkipsLookup(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(null);
        stubCancel(PgCancelFailure.UNKNOWN, PgCancelResults.PG_SERVER_ERROR);

        String cancelOutput = cancelCapturing(output, "CANCEL_FAILED");

        verifyPgCalls(1, 0);
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isEqualTo(1);
        assertUntouched();
    }

    @Test
    @DisplayName("C9 PG 취소 응답을 기다리는 사이 조리가 시작되면 200 ALREADY_PREPARING이고 PG_DB_MISMATCH 1회·결제 COMPLETED·주문 PREPARING·혜택 그대로다")
    void preparingDuringPgCancelLogsMismatch(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willAnswer(invocation -> {
                jdbc.update("UPDATE ORDERS SET order_status = 'PREPARING' WHERE id = ?", orderId);
                return PgCancelResults.succeeded();
            });

        String cancelOutput = cancelCapturing(output, "ALREADY_PREPARING");

        verifyPgCalls(1, 0);
        assertThat(countOccurrences(cancelOutput, PG_DB_MISMATCH_MARKER)).isEqualTo(1);
        assertPayment("COMPLETED");
        assertOrder("PREPARING");
        assertBenefitsUntouched();
    }

    @Test
    @DisplayName("C10 결과 불명으로 실패한 취소를 다시 누르면 조회로 회복돼 200 SUCCESS이고 PG 취소 2회·조회 2회·환급 이력 1건이다")
    void retryAfterUnknownRecoversByLookup() throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willReturn(
                PgCancelResults.failed(PgCancelFailure.UNKNOWN, PgCancelResults.PG_SERVER_ERROR),
                PgCancelResults.failed(PgCancelFailure.ALREADY_CANCELED, PgCancelResults.ALREADY_CANCELED_PAYMENT)
            );
        given(pgPaymentGatewayPort.lookupCancellation(any(), any(), any()))
            .willReturn(
                PgCancelLookupResults.lookupUnknown(PgCancelResults.PG_SERVER_ERROR),
                PgCancelLookupResults.canceled()
            );

        cancel()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("CANCEL_FAILED"));
        assertUntouched();

        cancel()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("SUCCESS"));

        verifyPgCalls(2, 2);
        assertCancelled();
    }

    @Test
    @DisplayName("C11 PG가 환불 가능 잔액 불일치(NOT_MATCHES_REFUNDABLE_AMOUNT)로 거절해도 조회로 전액 취소가 확인되면 200 SUCCESS이고 혜택 복원이 1회 반영된다")
    void balanceMismatchConfirmedByLookupAppliesCancellation(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(PgCancelFailure.BALANCE_MISMATCH, PgCancelResults.NOT_MATCHES_REFUNDABLE_AMOUNT);
        stubLookup(PgCancelLookupResults.canceled());

        String cancelOutput = cancelCapturing(output, "SUCCESS");

        verifyPgCalls(1, 1);
        verify(pgPaymentGatewayPort).cancelPayment("TOSS", PG_TID, CANCEL_REASON, FINAL_AMOUNT);
        assertCancelled();
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isZero();
    }

    @Test
    @DisplayName("C11 대조 잔액 불일치 거절 후 조회가 일부 취소(PARTIAL_CANCELED)면 200 CANCEL_FAILED이고 PG_CANCEL_UNKNOWN 1회·DB 그대로다")
    void balanceMismatchWithPartialCancelFails(CapturedOutput output) throws Exception {
        seedCompletedPgPayment(PG_ORDER_ID);
        stubCancel(PgCancelFailure.BALANCE_MISMATCH, PgCancelResults.NOT_MATCHES_REFUNDABLE_AMOUNT);
        stubLookup(PgCancelLookupResults.partialCanceled());

        String cancelOutput = cancelCapturing(output, "CANCEL_FAILED");

        verifyPgCalls(1, 1);
        assertThat(countOccurrences(cancelOutput, PG_CANCEL_UNKNOWN_MARKER)).isEqualTo(1);
        assertUntouched();
    }

    private static Stream<Arguments> unconfirmedLookups() {
        List<PgCancelLookupResult> lookups = List.of(
            PgCancelLookupResults.notCanceled(),
            PgCancelLookupResults.partialCanceled(),
            PgCancelLookupResults.paymentMismatch(),
            PgCancelLookupResults.lookupNotFound(),
            PgCancelLookupResults.lookupUnknown(PgCancelResults.PG_SERVER_ERROR)
        );
        return Stream.of(PgCancelFailure.ALREADY_CANCELED, PgCancelFailure.UNKNOWN)
            .flatMap(failure -> lookups.stream().map(lookup -> Arguments.of(failure, lookup)));
    }

    private static String errorCodeOf(PgCancelFailure failure) {
        if (failure == PgCancelFailure.ALREADY_CANCELED) {
            return PgCancelResults.ALREADY_CANCELED_PAYMENT;
        }
        return PgCancelResults.PG_SERVER_ERROR;
    }

    private void seedCompletedPgPayment(String pgOrderId) {
        orderId = fixtures.insertDiscountedOrder(
            ownerId, shopId, ORDER_NUMBER, "CONFIRMED",
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, USED_POINT
        );
        paymentId = fixtures.insertCompletedTossPayment(orderId, PG_TID, pgOrderId, FINAL_AMOUNT);
    }

    private void stubCancel(PgCancelFailure failure, String errorCode) {
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willReturn(PgCancelResults.failed(failure, errorCode));
    }

    private void stubLookup(PgCancelLookupResult lookup) {
        given(pgPaymentGatewayPort.lookupCancellation(any(), any(), any()))
            .willReturn(lookup);
    }

    private ResultActions cancel() throws Exception {
        String body = """
            {"cancelReason":"%s"}
            """.formatted(CANCEL_REASON);
        return mockMvc.perform(post(CANCEL_PATH, paymentId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private String cancelCapturing(CapturedOutput output, String expectedCode) throws Exception {
        int outputBeforeCancel = output.getAll().length();
        cancel()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value(expectedCode));
        return output.getAll().substring(outputBeforeCancel);
    }

    private void verifyPgCalls(int cancelCount, int lookupCount) {
        verify(pgPaymentGatewayPort, times(cancelCount)).cancelPayment(any(), any(), any(), anyInt());
        if (lookupCount == 0) {
            verify(pgPaymentGatewayPort, never()).lookupCancellation(any(), any(), any());
            return;
        }
        verify(pgPaymentGatewayPort, times(lookupCount)).lookupCancellation(any(), any(), any());
    }

    private void assertUntouched() {
        assertPayment("COMPLETED");
        assertOrder("CONFIRMED");
        assertBenefitsUntouched();
    }

    private void assertBenefitsUntouched() {
        assertThat(couponUsed()).isTrue();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE_AFTER_USE);
        assertThat(refundHistories()).isEmpty();
        assertThat(settlements()).isEmpty();
    }

    private void assertCancelled() {
        assertPayment("CANCELLED");
        assertOrder("CANCELLED");
        assertThat(couponUsed()).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE_AFTER_REFUND);
        List<Map<String, Object>> refunds = refundHistories();
        assertThat(refunds).hasSize(1);
        assertThat(refunds.get(0))
            .containsEntry("point_amount", USED_POINT)
            .containsEntry("reason", POINT_REFUND_REASON);
        List<Map<String, Object>> settlements = settlements();
        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0))
            .containsEntry("settlement_type", "CANCELLATION")
            .containsEntry("status", "COMPLETED");
        assertThat(settlements.get(0).get("settled_at")).isNotNull();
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

    private static int countOccurrences(String text, String token) {
        int occurrences = 0;
        int from = text.indexOf(token);
        while (from >= 0) {
            occurrences++;
            from = text.indexOf(token, from + token.length());
        }
        return occurrences;
    }
}
