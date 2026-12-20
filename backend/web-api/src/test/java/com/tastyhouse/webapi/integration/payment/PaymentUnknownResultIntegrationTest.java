package com.tastyhouse.webapi.integration.payment;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.out.PgConfirmFailure;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.PgConfirmResults;
import com.tastyhouse.webapi.integration.support.PgLookupResults;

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
class PaymentUnknownResultIntegrationTest extends IntegrationTestSupport {

    private static final String CONFIRM_PATH = "/api/payments/v1/toss/confirm";
    private static final String CANCEL_PATH = "/api/payments/v1/{id}/cancel";
    private static final String PAYMENT_KEY = "integration-unknown-payment-key";
    private static final String PG_ORDER_ID = "integration-unknown-pg-order-1";
    private static final String PG_CONFIRM_UNKNOWN_MARKER = "PG_CONFIRM_UNKNOWN";
    private static final String PG_DB_MISMATCH_MARKER = "PG_DB_MISMATCH";
    private static final String UNKNOWN_ERROR_CODE = "UNKNOWN_PAYMENT_ERROR";
    private static final int AMOUNT = 10_000;
    private static final int MISMATCHED_AMOUNT = 9_000;
    private static final long RECONCILE_WINDOW_FROM_MINUTES = 9;
    private static final long RECONCILE_WINDOW_TO_MINUTES = 11;

    private long ownerId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedPendingPayment() {
        ownerId = fixtures.insertMember("unknown-result-owner");
        long shopId = fixtures.insertShop("승인 결과 불명 통합 테스트 가게");
        orderId = fixtures.insertPendingOrder(ownerId, shopId, "INTEGRATION-UNKNOWN-ORDER-1", AMOUNT);
        paymentId = fixtures.insertPendingCardPayment(orderId, PG_ORDER_ID, AMOUNT);
    }

    @Test
    @DisplayName("U0 PG가 명확히 거절하면 조회하지 않고 400 PAYMENT_APPROVAL_FAILED이며 결제 FAILED·주문 PENDING이다")
    void rejectionDoesNotLookup() throws Exception {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(PgConfirmResults.rejected(PAYMENT_KEY));

        confirm()
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_FAILED"));

        verify(pgPaymentGatewayPort, never()).lookupPayment(any(), any());
        assertPayment("FAILED");
        assertOrder("PENDING");
    }

    @ParameterizedTest
    @EnumSource(value = PgConfirmFailure.class, names = {"UNKNOWN", "NO_RESPONSE", "CONCURRENT_REQUEST", "ALREADY_PROCESSED"})
    @DisplayName("U1 승인 결과가 불명확해도 조회로 승인이 확인되면 200이고 결제 COMPLETED·주문 CONFIRMED·토스 거래기록 1행이다")
    void lookupApprovedCompletesPayment(PgConfirmFailure failure) throws Exception {
        stubConfirmFailed(failure);
        given(pgPaymentGatewayPort.lookupPayment(any(), any()))
            .willReturn(PgLookupResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT));

        confirm()
            .andExpect(status().isOk());

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        Map<String, Object> payment = paymentRow();
        assertThat(payment)
            .containsEntry("payment_status", "COMPLETED")
            .containsEntry("pg_tid", PAYMENT_KEY);
        assertThat(payment.get("approved_at")).isNotNull();
        assertOrder("CONFIRMED");
        assertThat(tossRecordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("U2 결과 불명 후 조회가 미승인이면 400 PAYMENT_APPROVAL_FAILED이고 결제 FAILED·주문 PENDING이며, 실패 스텁의 detail이 null이라 토스 거래기록은 0행이다")
    void lookupNotApprovedFailsPayment() throws Exception {
        stubConfirmFailed(PgConfirmFailure.UNKNOWN);
        given(pgPaymentGatewayPort.lookupPayment(any(), any()))
            .willReturn(PgLookupResults.notApproved(PAYMENT_KEY));

        confirm()
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_FAILED"));

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        assertPayment("FAILED");
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
    }

    @Test
    @DisplayName("U3 승인 UNKNOWN 후 조회도 불명이면 503 PAYMENT_APPROVAL_UNCONFIRMED이고 결제는 시도 토큰을 폐기한 채 대사 대상 PENDING으로 남으며, 그 결제의 본인 취소는 PG 환불 없이 409 PAYMENT_CANCEL_UNCONFIRMED다(실패 스텁 detail null이라 거래기록 0행)")
    void unknownThenLookupUnknownLeavesReconcilablePaymentWithExpiredToken(CapturedOutput output) throws Exception {
        stubConfirmFailed(PgConfirmFailure.UNKNOWN);
        given(pgPaymentGatewayPort.lookupPayment(any(), any()))
            .willReturn(PgLookupResults.unknown(PAYMENT_KEY));

        int outputBeforeConfirm = output.getAll().length();
        confirm()
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_UNCONFIRMED"));
        String confirmOutput = output.getAll().substring(outputBeforeConfirm);

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        assertUnconfirmedPayment();
        assertThat(paymentRow().get("pg_attempt_token")).isNull();
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
        assertThat(countOccurrences(confirmOutput, PG_CONFIRM_UNKNOWN_MARKER)).isEqualTo(1);

        cancel()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_CANCEL_UNCONFIRMED"));

        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any(), anyInt());
        assertUnconfirmedPayment();
        assertOrder("PENDING");
    }

    @Test
    @DisplayName("U4 승인 NO_RESPONSE 후 조회도 불명이면 503 PAYMENT_APPROVAL_UNCONFIRMED이고 결제는 시도 토큰을 유지한 채 대사 대상 PENDING으로 남는다(실패 스텁 detail null이라 거래기록 0행)")
    void noResponseThenLookupUnknownKeepsToken(CapturedOutput output) throws Exception {
        stubConfirmFailed(PgConfirmFailure.NO_RESPONSE);
        given(pgPaymentGatewayPort.lookupPayment(any(), any()))
            .willReturn(PgLookupResults.unknown(PAYMENT_KEY));

        int outputBeforeConfirm = output.getAll().length();
        confirm()
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_UNCONFIRMED"));
        String confirmOutput = output.getAll().substring(outputBeforeConfirm);

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        assertUnconfirmedPayment();
        assertThat(paymentRow().get("pg_attempt_token")).isNotNull();
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
        assertThat(countOccurrences(confirmOutput, PG_CONFIRM_UNKNOWN_MARKER)).isEqualTo(1);
    }

    @Test
    @DisplayName("U5 승인 UNKNOWN·조회 불명 뒤 같은 paymentKey로 재승인하면 200이고, 시도 토큰을 폐기·재발급했으므로 두 승인 요청의 멱등키가 다르다")
    void retryAfterUnknownUsesNewIdempotencyKey() throws Exception {
        List<String> idempotencyKeys = retryAfterUnconfirmed(PgConfirmFailure.UNKNOWN);

        assertThat(idempotencyKeys).hasSize(2).doesNotContainNull();
        assertThat(idempotencyKeys.get(0)).isNotEqualTo(idempotencyKeys.get(1));
    }

    @Test
    @DisplayName("U6 승인 NO_RESPONSE·조회 불명 뒤 같은 paymentKey로 재승인하면 200이고, 시도 토큰을 유지했으므로 두 승인 요청의 멱등키가 같다")
    void retryAfterNoResponseReusesIdempotencyKey() throws Exception {
        List<String> idempotencyKeys = retryAfterUnconfirmed(PgConfirmFailure.NO_RESPONSE);

        assertThat(idempotencyKeys).hasSize(2).doesNotContainNull();
        assertThat(idempotencyKeys.get(0)).isEqualTo(idempotencyKeys.get(1));
    }

    @Test
    @DisplayName("U7 결과 불명 후 조회로 승인을 확인했지만 승인 금액이 결제 금액과 다르면 503 PAYMENT_APPROVAL_UNCONFIRMED이고 결제·주문 PENDING·거래기록 0행·PG_DB_MISMATCH 1회다")
    void lookupApprovedWithDifferentAmountIsNotApplied(CapturedOutput output) throws Exception {
        stubConfirmFailed(PgConfirmFailure.UNKNOWN);
        given(pgPaymentGatewayPort.lookupPayment(any(), any()))
            .willReturn(PgLookupResults.approved(PAYMENT_KEY, PG_ORDER_ID, MISMATCHED_AMOUNT, AMOUNT));

        int outputBeforeConfirm = output.getAll().length();
        confirm()
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_UNCONFIRMED"));
        String confirmOutput = output.getAll().substring(outputBeforeConfirm);

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        assertPayment("PENDING");
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
        assertThat(countOccurrences(confirmOutput, PG_DB_MISMATCH_MARKER)).isEqualTo(1);
    }

    @Test
    @DisplayName("U8 승인 응답을 기다리는 사이 주문이 취소된 상황에서 조회로 승인을 확인하면 503 PAYMENT_APPROVAL_UNCONFIRMED이고 결제 COMPLETED·주문 CANCELLED(환불 필요 상태)·PG_DB_MISMATCH 1회다")
    void lookupApprovedAfterOrderCancelledLeavesRefundNeededState(CapturedOutput output) throws Exception {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willAnswer(invocation -> {
                jdbc.update("UPDATE ORDERS SET order_status = 'CANCELLED' WHERE id = ?", orderId);
                return PgConfirmResults.failed(PAYMENT_KEY, PgConfirmFailure.UNKNOWN, UNKNOWN_ERROR_CODE);
            });
        given(pgPaymentGatewayPort.lookupPayment(any(), any()))
            .willReturn(PgLookupResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT));

        int outputBeforeConfirm = output.getAll().length();
        confirm()
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_UNCONFIRMED"));
        String confirmOutput = output.getAll().substring(outputBeforeConfirm);

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        assertPayment("COMPLETED");
        assertOrder("CANCELLED");
        assertThat(tossRecordCount()).isEqualTo(1);
        assertThat(countOccurrences(confirmOutput, PG_DB_MISMATCH_MARKER)).isEqualTo(1);
    }

    private List<String> retryAfterUnconfirmed(PgConfirmFailure firstFailure) throws Exception {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(
                PgConfirmResults.failed(PAYMENT_KEY, firstFailure, UNKNOWN_ERROR_CODE),
                PgConfirmResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT)
            );
        given(pgPaymentGatewayPort.lookupPayment(any(), any()))
            .willReturn(PgLookupResults.unknown(PAYMENT_KEY));

        confirm()
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_UNCONFIRMED"));
        confirm()
            .andExpect(status().isOk());

        assertPayment("COMPLETED");
        ArgumentCaptor<String> idempotencyKey = ArgumentCaptor.forClass(String.class);
        verify(pgPaymentGatewayPort, times(2))
            .confirmPayment(any(), any(), any(), any(), anyInt(), idempotencyKey.capture());
        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        return idempotencyKey.getAllValues();
    }

    private void stubConfirmFailed(PgConfirmFailure failure) {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(PgConfirmResults.failed(PAYMENT_KEY, failure, UNKNOWN_ERROR_CODE));
    }

    private ResultActions confirm() throws Exception {
        String body = """
            {"paymentKey":"%s","pgOrderId":"%s","amount":%d}
            """.formatted(PAYMENT_KEY, PG_ORDER_ID, AMOUNT);
        return mockMvc.perform(post(CONFIRM_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultActions cancel() throws Exception {
        String body = """
            {"cancelReason":"고객 단순 변심"}
            """;
        return mockMvc.perform(post(CANCEL_PATH, paymentId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void assertUnconfirmedPayment() {
        assertThat(paymentRow())
            .containsEntry("payment_status", "PENDING")
            .containsEntry("pg_provider", "TOSS")
            .containsEntry("pg_tid", null)
            .containsEntry("reconcile_attempt_count", 0);
        LocalDateTime now = LocalDateTime.now();
        Integer scheduled = jdbc.queryForObject(
            "SELECT COUNT(*) FROM PAYMENT WHERE id = ? AND reconcile_next_at BETWEEN ? AND ?",
            Integer.class, paymentId,
            now.plusMinutes(RECONCILE_WINDOW_FROM_MINUTES), now.plusMinutes(RECONCILE_WINDOW_TO_MINUTES));
        assertThat(scheduled).isEqualTo(1);
        Integer reconcileTargets = jdbc.queryForObject(
            "SELECT COUNT(*) FROM PAYMENT WHERE id = ? AND payment_status = 'PENDING' AND pg_provider IS NOT NULL "
                + "AND (reconcile_next_at IS NULL OR reconcile_next_at <= ?)",
            Integer.class, paymentId, now.plusMinutes(RECONCILE_WINDOW_TO_MINUTES));
        assertThat(reconcileTargets).isEqualTo(1);
    }

    private Map<String, Object> paymentRow() {
        return jdbc.queryForMap(
            "SELECT payment_status, pg_provider, pg_attempt_token, pg_tid, approved_at, reconcile_attempt_count "
                + "FROM PAYMENT WHERE id = ?",
            paymentId);
    }

    private void assertPayment(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, paymentId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private void assertOrder(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private int tossRecordCount() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM TOSS_PAYMENT_RECORD WHERE payment_id = ?", Integer.class, paymentId);
        return count == null ? 0 : count;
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
