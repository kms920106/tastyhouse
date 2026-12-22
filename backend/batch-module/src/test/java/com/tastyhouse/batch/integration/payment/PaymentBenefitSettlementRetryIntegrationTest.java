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

import com.tastyhouse.application.payment.port.in.RetryPaymentBenefitSettlementsUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class PaymentBenefitSettlementRetryIntegrationTest extends IntegrationTestSupport {

    private static final int AMOUNT = 20_000;
    private static final int USED_POINT = 1_000;
    private static final int POINT_BALANCE = 4_000;
    private static final int EARNED_POINT = 500;
    private static final String CANCELLATION = "CANCELLATION";
    private static final String ON_SITE_EARN = "ON_SITE_EARN";
    private static final String REFUND_REASON = "결제 취소 환불";
    private static final String RECLAIM_REASON = "결제 취소 적립금 회수";
    private static final String RETRY_FAILED_MARKER = "PAYMENT_SETTLEMENT_RETRY_FAILED";
    private static final long JOB_TIMEOUT_SECONDS = 10;

    @Autowired
    private RetryPaymentBenefitSettlementsUseCase retryPaymentBenefitSettlementsUseCase;

    private long memberId;
    private long shopId;
    private LocalDateTime sixMinutesAgo;

    @BeforeEach
    void seedMemberAndShop() {
        sixMinutesAgo = LocalDateTime.now().minusMinutes(6);
        memberId = fixtures.insertMember("settlement-retry-member");
        shopId = fixtures.insertShop("정산 재처리 통합 테스트 가게");
    }

    @Test
    @DisplayName("S1 PENDING 취소 정산을 재처리하면 정산 행 COMPLETED·처리 시각 기록·시도 1회이고 쿠폰 복원, 포인트 1,000 환급 이력 1행이 남는다")
    void pendingCancellationIsSettled() {
        long paymentId = seedPayment("BATCH-SETTLE-CANCEL", "CANCELLED", "CANCELLED", "CREDIT_CARD");
        long memberCouponId = seedUsedCoupon();
        fixtures.insertPoint(memberId, POINT_BALANCE);
        long settlementId = fixtures.insertSettlement(
            paymentId, CANCELLATION, "PENDING", memberId, memberCouponId, USED_POINT, 0, sixMinutesAgo
        );

        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();

        assertThat(settlementStatus(settlementId)).isEqualTo("COMPLETED");
        assertThat(settledAt(settlementId)).isNotNull();
        assertThat(retryAttemptCount(settlementId)).isEqualTo(1);
        assertThat(couponUsed(memberCouponId)).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE + USED_POINT);
        assertThat(historyCount(REFUND_REASON)).isEqualTo(1);
    }

    @Test
    @DisplayName("S2 PENDING 현장 결제 적립 정산을 재처리하면 POINT 행이 없어도 만들어 500을 적립하고 정산 행 COMPLETED, 적립 이력 1행이다")
    void pendingOnSiteEarnCreatesPointAndEarns() {
        long paymentId = seedPayment("BATCH-SETTLE-EARN", "CONFIRMED", "COMPLETED", "CASH_ON_SITE");
        long settlementId = fixtures.insertSettlement(
            paymentId, ON_SITE_EARN, "PENDING", memberId, null, 0, EARNED_POINT, sixMinutesAgo
        );

        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();

        assertThat(settlementStatus(settlementId)).isEqualTo("COMPLETED");
        assertThat(pointBalance()).isEqualTo(EARNED_POINT);
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'EARNED' AND point_amount = ?",
            Integer.class, memberId, EARNED_POINT
        )).isEqualTo(1);
    }

    @Test
    @DisplayName("S3 포인트 행이 없어 환급이 실패하면 리스너 트랜잭션 전체가 롤백돼 쿠폰도 사용 중으로 남고 백오프되며, 포인트 행을 넣고 다음 시각이 오면 회복돼 시도 횟수 2로 COMPLETED가 된다")
    void failedSettlementRollsBackAndRecoversAfterBackoff(CapturedOutput output) {
        long paymentId = seedPayment("BATCH-SETTLE-RECOVER", "CANCELLED", "CANCELLED", "CREDIT_CARD");
        long memberCouponId = seedUsedCoupon();
        long settlementId = fixtures.insertSettlement(
            paymentId, CANCELLATION, "PENDING", memberId, memberCouponId, USED_POINT, 0, sixMinutesAgo
        );

        int outputBefore = output.getAll().length();
        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();
        String firstRunOutput = output.getAll().substring(outputBefore);

        assertThat(settlementStatus(settlementId)).isEqualTo("PENDING");
        assertThat(couponUsed(memberCouponId)).isTrue();
        assertThat(retryAttemptCount(settlementId)).isEqualTo(1);
        assertThat(retryNextAt(settlementId)).isAfter(LocalDateTime.now());
        assertThat(countOccurrences(firstRunOutput, RETRY_FAILED_MARKER)).isEqualTo(1);

        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();

        assertThat(settlementStatus(settlementId)).isEqualTo("PENDING");
        assertThat(couponUsed(memberCouponId)).isTrue();
        assertThat(retryAttemptCount(settlementId)).isEqualTo(1);

        fixtures.insertPoint(memberId, 0);
        fixtures.setSettlementRetryNextAt(settlementId, LocalDateTime.now().minusMinutes(1));

        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();

        assertThat(settlementStatus(settlementId)).isEqualTo("COMPLETED");
        assertThat(settledAt(settlementId)).isNotNull();
        assertThat(couponUsed(memberCouponId)).isFalse();
        assertThat(pointBalance()).isEqualTo(USED_POINT);
        assertThat(historyCount(REFUND_REASON)).isEqualTo(1);
        assertThat(retryAttemptCount(settlementId)).isEqualTo(2);
    }

    @Test
    @DisplayName("S4 적립 정산이 PENDING인 채로 취소 정산을 재처리하면 적립 행은 VOIDED로 닫히고 회수 이력은 없으며 취소 정산은 COMPLETED다")
    void cancellationVoidsPendingOnSiteEarn() {
        long paymentId = seedPayment("BATCH-SETTLE-VOID", "CANCELLED", "CANCELLED", "CASH_ON_SITE");
        long cancellationId = fixtures.insertSettlement(
            paymentId, CANCELLATION, "PENDING", memberId, null, 0, EARNED_POINT, sixMinutesAgo
        );
        long earnId = fixtures.insertSettlement(
            paymentId, ON_SITE_EARN, "PENDING", memberId, null, 0, EARNED_POINT, sixMinutesAgo
        );
        fixtures.setSettlementRetryNextAt(earnId, LocalDateTime.now().plusHours(1));

        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();

        assertThat(settlementStatus(earnId)).isEqualTo("VOIDED");
        assertThat(historyCount(RECLAIM_REASON)).isZero();
        assertThat(settlementStatus(cancellationId)).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("S5 생성 5분 미만인 PENDING 정산과 이미 COMPLETED인 정산은 재처리 대상이 아니라 그대로이고 시도 횟수 0이다")
    void outOfScopeSettlementsAreUntouched() {
        long recentPaymentId = seedPayment("BATCH-SETTLE-RECENT", "CANCELLED", "CANCELLED", "CREDIT_CARD");
        long completedPaymentId = seedPayment("BATCH-SETTLE-DONE", "CANCELLED", "CANCELLED", "CREDIT_CARD");
        fixtures.insertPoint(memberId, POINT_BALANCE);
        long recentId = fixtures.insertSettlement(
            recentPaymentId, CANCELLATION, "PENDING", memberId, null, USED_POINT, 0, LocalDateTime.now().minusMinutes(1)
        );
        long completedId = fixtures.insertSettlement(
            completedPaymentId, CANCELLATION, "COMPLETED", memberId, null, USED_POINT, 0, sixMinutesAgo
        );

        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();

        assertThat(settlementStatus(recentId)).isEqualTo("PENDING");
        assertThat(settlementStatus(completedId)).isEqualTo("COMPLETED");
        assertThat(retryAttemptCount(recentId)).isZero();
        assertThat(retryAttemptCount(completedId)).isZero();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE);
        assertThat(historyCount(REFUND_REASON)).isZero();
    }

    @Test
    @DisplayName("S6 같은 PENDING 취소 정산에 재처리 2실행이 동시에 돌아도 포인트 환급은 한 번만 반영된다")
    void concurrentRetriesRefundOnce() throws Exception {
        long paymentId = seedPayment("BATCH-SETTLE-CONCURRENT", "CANCELLED", "CANCELLED", "CREDIT_CARD");
        long memberCouponId = seedUsedCoupon();
        fixtures.insertPoint(memberId, POINT_BALANCE);
        long settlementId = fixtures.insertSettlement(
            paymentId, CANCELLATION, "PENDING", memberId, memberCouponId, USED_POINT, 0, sixMinutesAgo
        );

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> jobs = List.of(
                executor.submit(() -> runAfter(start)),
                executor.submit(() -> runAfter(start))
            );
            start.countDown();
            for (Future<?> job : jobs) {
                job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(settlementStatus(settlementId)).isEqualTo("COMPLETED");
        assertThat(historyCount(REFUND_REASON)).isEqualTo(1);
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE + USED_POINT);
    }

    @Test
    @DisplayName("S7 같은 PENDING 현장 결제 적립 정산에 재처리 2실행이 동시에 돌아도 적립 이력은 1행이고 잔액은 +500 한 번, 정산 행 COMPLETED·시도 1회다(허용 대조 S2)")
    void concurrentOnSiteEarnRetriesEarnOnce() throws Exception {
        long paymentId = seedPayment("BATCH-SETTLE-EARN-CONCURRENT", "CONFIRMED", "COMPLETED", "CASH_ON_SITE");
        long settlementId = fixtures.insertSettlement(
            paymentId, ON_SITE_EARN, "PENDING", memberId, null, 0, EARNED_POINT, sixMinutesAgo
        );

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> jobs = List.of(
                executor.submit(() -> runAfter(start)),
                executor.submit(() -> runAfter(start))
            );
            start.countDown();
            for (Future<?> job : jobs) {
                job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        assertThat(settlementStatus(settlementId)).isEqualTo("COMPLETED");
        assertThat(retryAttemptCount(settlementId)).isEqualTo(1);
        assertThat(pointBalance()).isEqualTo(EARNED_POINT);
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'EARNED'",
            Integer.class, memberId
        )).isEqualTo(1);
    }

    @Test
    @DisplayName("S8 같은 결제의 PENDING 적립 정산과 PENDING 취소 정산을 재처리 2실행이 동시에 처리해도 교착 없이 둘 다 PENDING을 벗어나고, 적립 후 회수(둘 다 COMPLETED) 또는 적립 VOIDED·이력 0행 중 정확히 하나이며 잔액 순합은 0이다(확률적, 갈래는 단언하지 않음, 허용 대조 S2·S4)")
    void concurrentEarnAndCancellationNetToZero() throws Exception {
        long paymentId = seedPayment("BATCH-SETTLE-EARN-CANCEL-RACE", "CANCELLED", "CANCELLED", "CASH_ON_SITE");
        fixtures.insertPoint(memberId, POINT_BALANCE);
        long earnId = fixtures.insertSettlement(
            paymentId, ON_SITE_EARN, "PENDING", memberId, null, 0, EARNED_POINT, sixMinutesAgo
        );
        long cancellationId = fixtures.insertSettlement(
            paymentId, CANCELLATION, "PENDING", memberId, null, 0, EARNED_POINT, sixMinutesAgo
        );
        fixtures.setSettlementRetryNextAt(earnId, LocalDateTime.now().minusMinutes(1));
        fixtures.setSettlementRetryNextAt(cancellationId, LocalDateTime.now().minusMinutes(1));

        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<?>> jobs = List.of(
                executor.submit(() -> runAfter(start)),
                executor.submit(() -> runAfter(start))
            );
            start.countDown();
            for (Future<?> job : jobs) {
                job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        String earnStatus = settlementStatus(earnId);
        String cancellationStatus = settlementStatus(cancellationId);
        int earnedHistory = earnedHistoryCount();
        int reclaimHistory = historyCount(RECLAIM_REASON);

        assertThat(earnStatus).isNotEqualTo("PENDING");
        assertThat(cancellationStatus).isEqualTo("COMPLETED");
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE);

        boolean earnedThenReclaimed = earnStatus.equals("COMPLETED") && earnedHistory == 1 && reclaimHistory == 1;
        boolean voidedBeforeEarn = earnStatus.equals("VOIDED") && earnedHistory == 0 && reclaimHistory == 0;
        assertThat(earnedThenReclaimed ^ voidedBeforeEarn)
            .as("적립 정산=%s, 적립 이력=%d, 회수 이력=%d", earnStatus, earnedHistory, reclaimHistory)
            .isTrue();
    }

    private void runAfter(CountDownLatch start) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();
    }

    private long seedPayment(String orderNumber, String orderStatus, String paymentStatus, String paymentMethod) {
        long orderId = fixtures.insertOrder(memberId, shopId, orderNumber, orderStatus, AMOUNT, sixMinutesAgo);
        return fixtures.insertPayment(orderId, paymentStatus, paymentMethod, null, null, AMOUNT, sixMinutesAgo);
    }

    private long seedUsedCoupon() {
        long couponId = fixtures.insertAmountCoupon("정산 재처리 쿠폰", 2_000);
        return fixtures.insertUsedMemberCoupon(memberId, couponId);
    }

    private String settlementStatus(long settlementId) {
        return jdbc.queryForObject(
            "SELECT status FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", String.class, settlementId
        );
    }

    private Timestamp settledAt(long settlementId) {
        return jdbc.queryForObject(
            "SELECT settled_at FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", Timestamp.class, settlementId
        );
    }

    private int retryAttemptCount(long settlementId) {
        return jdbc.queryForObject(
            "SELECT retry_attempt_count FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", Integer.class, settlementId
        );
    }

    private LocalDateTime retryNextAt(long settlementId) {
        return jdbc.queryForObject(
            "SELECT retry_next_at FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", Timestamp.class, settlementId
        ).toLocalDateTime();
    }

    private boolean couponUsed(long memberCouponId) {
        return Boolean.TRUE.equals(
            jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId)
        );
    }

    private int pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private int historyCount(String reason) {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ? AND reason = ?", Integer.class, memberId, reason
        );
    }

    private int earnedHistoryCount() {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'EARNED'", Integer.class, memberId
        );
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
