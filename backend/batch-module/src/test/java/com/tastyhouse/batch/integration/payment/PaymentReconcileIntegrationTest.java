package com.tastyhouse.batch.integration.payment;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.tastyhouse.application.payment.port.in.ReconcileUnconfirmedPaymentsUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;
import com.tastyhouse.batch.integration.support.PgLookupResults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(OutputCaptureExtension.class)
class PaymentReconcileIntegrationTest extends IntegrationTestSupport {

    private static final int AMOUNT = 20_000;
    private static final int MISMATCHED_AMOUNT = 19_000;
    private static final String PG_PROVIDER = "TOSS";
    private static final String PG_ORDER_ID = "batch-reconcile-pg-order-1";
    private static final String PAYMENT_KEY = "batch-reconcile-payment-key";
    private static final String PG_DB_MISMATCH_MARKER = "PG_DB_MISMATCH";
    private static final String PG_CONFIRM_UNKNOWN_MARKER = "PG_CONFIRM_UNKNOWN";
    private static final long JOB_TIMEOUT_SECONDS = 10;

    @Autowired
    private ReconcileUnconfirmedPaymentsUseCase reconcileUnconfirmedPaymentsUseCase;

    private long memberId;
    private long shopId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedUnconfirmedPayment() {
        LocalDateTime twentyMinutesAgo = LocalDateTime.now().minusMinutes(20);
        memberId = fixtures.insertMember("reconcile-member");
        shopId = fixtures.insertShop("대사 통합 테스트 가게");
        orderId = fixtures.insertOrder(memberId, shopId, "BATCH-RECONCILE-1", "PENDING", AMOUNT, twentyMinutesAgo);
        paymentId = fixtures.insertPayment(orderId, "PENDING", "CREDIT_CARD", PG_PROVIDER, PG_ORDER_ID, AMOUNT, twentyMinutesAgo);
        fixtures.setReconcileSchedule(paymentId, 0, LocalDateTime.now().minusMinutes(1));
    }

    @Test
    @DisplayName("R1 PG 조회가 승인(금액 일치)이면 결제 COMPLETED·pg_tid 기록, 주문 CONFIRMED, 토스 거래기록 1행, 대사 시도 횟수 1이고 조회는 1회다")
    void approvedLookupCompletesPaymentAndConfirmsOrder() {
        given(pgPaymentGatewayPort.lookupPayment(PG_PROVIDER, PG_ORDER_ID))
            .willReturn(PgLookupResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT));

        reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();

        assertThat(paymentStatus()).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("SELECT pg_tid FROM PAYMENT WHERE id = ?", String.class, paymentId))
            .isEqualTo(PAYMENT_KEY);
        assertThat(orderStatus()).isEqualTo("CONFIRMED");
        assertThat(tossRecordCount()).isEqualTo(1);
        assertThat(attemptCount(paymentId)).isEqualTo(1);
        verify(pgPaymentGatewayPort, times(1)).lookupPayment(PG_PROVIDER, PG_ORDER_ID);
    }

    @Test
    @DisplayName("R2 PG 조회가 미승인(REJECTED)이면 결제 FAILED이고 주문은 PENDING 그대로다")
    void notApprovedLookupFailsPaymentOnly() {
        given(pgPaymentGatewayPort.lookupPayment(PG_PROVIDER, PG_ORDER_ID))
            .willReturn(PgLookupResults.notApproved(PAYMENT_KEY));

        reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();

        assertThat(paymentStatus()).isEqualTo("FAILED");
        assertThat(orderStatus()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("R3 PG 조회도 불명이면 결제 PENDING·시도 1회·다음 시각 미래·PG_CONFIRM_UNKNOWN 1회이고, 곧바로 다시 돌려도 백오프로 조회가 늘지 않는다")
    void unknownLookupBacksOff(CapturedOutput output) {
        given(pgPaymentGatewayPort.lookupPayment(PG_PROVIDER, PG_ORDER_ID))
            .willReturn(PgLookupResults.unknown(PAYMENT_KEY));

        int outputBefore = output.getAll().length();
        reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();
        String firstRunOutput = output.getAll().substring(outputBefore);

        assertThat(paymentStatus()).isEqualTo("PENDING");
        assertThat(attemptCount(paymentId)).isEqualTo(1);
        assertThat(reconcileNextAt(paymentId)).isAfter(LocalDateTime.now());
        assertThat(countOccurrences(firstRunOutput, PG_CONFIRM_UNKNOWN_MARKER)).isEqualTo(1);

        reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        assertThat(attemptCount(paymentId)).isEqualTo(1);
    }

    @Test
    @DisplayName("R4 PG 조회 승인 금액이 결제 금액과 다르면 결제·주문 PENDING, 토스 거래기록 0행, PG_DB_MISMATCH 1회다")
    void amountMismatchIsNotApplied(CapturedOutput output) {
        given(pgPaymentGatewayPort.lookupPayment(PG_PROVIDER, PG_ORDER_ID))
            .willReturn(PgLookupResults.approved(PAYMENT_KEY, PG_ORDER_ID, MISMATCHED_AMOUNT, AMOUNT));

        int outputBefore = output.getAll().length();
        reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();
        String runOutput = output.getAll().substring(outputBefore);

        assertThat(paymentStatus()).isEqualTo("PENDING");
        assertThat(orderStatus()).isEqualTo("PENDING");
        assertThat(tossRecordCount()).isZero();
        assertThat(countOccurrences(runOutput, PG_DB_MISMATCH_MARKER)).isEqualTo(1);
    }

    @Test
    @DisplayName("R5 승인 대기 중 주문이 취소됐는데 PG 조회가 승인이면 결제만 COMPLETED로 반영되고 주문은 CANCELLED(환불 필요)이며 PG_DB_MISMATCH 1회다")
    void approvedAfterOrderCancelledLeavesRefundNeededState(CapturedOutput output) {
        jdbc.update("UPDATE ORDERS SET order_status = 'CANCELLED' WHERE id = ?", orderId);
        given(pgPaymentGatewayPort.lookupPayment(PG_PROVIDER, PG_ORDER_ID))
            .willReturn(PgLookupResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT));

        int outputBefore = output.getAll().length();
        reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();
        String runOutput = output.getAll().substring(outputBefore);

        assertThat(paymentStatus()).isEqualTo("COMPLETED");
        assertThat(orderStatus()).isEqualTo("CANCELLED");
        assertThat(countOccurrences(runOutput, PG_DB_MISMATCH_MARKER)).isEqualTo(1);
    }

    @Test
    @DisplayName("R6 생성 10분 미만·pg_provider 없음·7일 초과·다음 대사 시각 미래인 결제는 대상이 아니라 PG 조회 0회, 시도 횟수 0이다")
    void outOfWindowPaymentsAreNotReconciled() {
        LocalDateTime now = LocalDateTime.now();
        fixtures.setReconcileSchedule(paymentId, 0, now.plusHours(1));
        long tooRecent = seedPayment("BATCH-RECONCILE-RECENT", "batch-reconcile-recent", PG_PROVIDER, now.minusMinutes(5));
        long noPgAttempt = seedPayment("BATCH-RECONCILE-NO-PG", "batch-reconcile-no-pg", null, now.minusMinutes(20));
        long tooOld = seedPayment("BATCH-RECONCILE-OLD", "batch-reconcile-old", PG_PROVIDER, now.minusDays(8));

        reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();

        verify(pgPaymentGatewayPort, never()).lookupPayment(any(), any());
        for (long id : List.of(paymentId, tooRecent, noPgAttempt, tooOld)) {
            assertThat(attemptCount(id)).isZero();
        }
    }

    @Test
    @DisplayName("R7 첫 실행이 PG 조회 중일 때 두 번째 실행이 끝까지 돌아도 조건부 선점 때문에 PG 조회는 정확히 1회이고 결제는 한 번만 COMPLETED로 반영된다")
    void concurrentRunsLookupOnce() throws Exception {
        CountDownLatch lookupEntered = new CountDownLatch(1);
        CountDownLatch releaseLookup = new CountDownLatch(1);
        given(pgPaymentGatewayPort.lookupPayment(PG_PROVIDER, PG_ORDER_ID)).willAnswer(invocation -> {
            lookupEntered.countDown();
            if (!releaseLookup.await(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("두 번째 실행이 끝나지 않아 조회 래치가 풀리지 않았다");
            }
            return PgLookupResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT);
        });

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> first = executor.submit(() -> reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments());
            assertThat(lookupEntered.await(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

            reconcileUnconfirmedPaymentsUseCase.reconcileUnconfirmedPayments();

            releaseLookup.countDown();
            first.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            releaseLookup.countDown();
            executor.shutdownNow();
        }

        verify(pgPaymentGatewayPort, times(1)).lookupPayment(any(), any());
        assertThat(paymentStatus()).isEqualTo("COMPLETED");
        assertThat(orderStatus()).isEqualTo("CONFIRMED");
        assertThat(tossRecordCount()).isEqualTo(1);
        assertThat(attemptCount(paymentId)).isEqualTo(1);
    }

    private long seedPayment(String orderNumber, String pgOrderId, String pgProvider, LocalDateTime createdAt) {
        long seededOrderId = fixtures.insertOrder(memberId, shopId, orderNumber, "PENDING", AMOUNT, createdAt);
        return fixtures.insertPayment(seededOrderId, "PENDING", "CREDIT_CARD", pgProvider, pgOrderId, AMOUNT, createdAt);
    }

    private String paymentStatus() {
        return jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, paymentId);
    }

    private String orderStatus() {
        return jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
    }

    private int tossRecordCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM TOSS_PAYMENT_RECORD WHERE payment_id = ?", Integer.class, paymentId);
    }

    private int attemptCount(long id) {
        return jdbc.queryForObject("SELECT reconcile_attempt_count FROM PAYMENT WHERE id = ?", Integer.class, id);
    }

    private LocalDateTime reconcileNextAt(long id) {
        return jdbc.queryForObject("SELECT reconcile_next_at FROM PAYMENT WHERE id = ?", Timestamp.class, id)
            .toLocalDateTime();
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
