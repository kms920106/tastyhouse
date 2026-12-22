package com.tastyhouse.batch.integration.order;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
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

import com.tastyhouse.application.order.port.in.CancelAbandonedOrdersUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;
import com.tastyhouse.batch.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class AbandonedOrderCancelRaceIntegrationTest extends IntegrationTestSupport {

    private static final int FINAL_AMOUNT = 20_000;
    private static final int USED_POINT = 1_000;
    private static final int POINT_BALANCE = 4_000;
    private static final String REFUND_REASON = "미결제 주문 자동 취소 환불";
    private static final String ADMIN_REFUND_REASON = "관리자 주문 취소 환불";
    private static final String PG_ORDER_ID = "batch-abandoned-pg-order-1";
    private static final long JOB_TIMEOUT_SECONDS = 10;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);
    private static final String RECHECK_SKIPPED_MARKER = "미결제 주문 자동 취소 재판정에서 탈락해 건너뜀";
    private static final String JOB_SUMMARY_SKIPPED_ONE = "취소 0 건, 건너뜀 1 건, 실패 0 건";
    private static final String JOB_FAILURE_MARKER = "미결제 주문 자동 취소 실패";

    @Autowired
    private CancelAbandonedOrdersUseCase cancelAbandonedOrdersUseCase;

    private long memberId;
    private long memberCouponId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedAbandonedOrder() {
        LocalDateTime twoHoursAgo = LocalDateTime.now().minusHours(2);
        memberId = fixtures.insertMember("abandoned-cancel-member");
        long shopId = fixtures.insertShop("미결제 자동 취소 통합 테스트 가게");
        long couponId = fixtures.insertAmountCoupon("미결제 자동 취소 쿠폰", 2_000);
        memberCouponId = fixtures.insertUsedMemberCoupon(memberId, couponId);
        fixtures.insertPoint(memberId, POINT_BALANCE);
        orderId = fixtures.insertOrder(memberId, shopId, "BATCH-ABANDONED-1", "PENDING", FINAL_AMOUNT, twoHoursAgo);
        fixtures.setOrderBenefits(orderId, memberCouponId, USED_POINT);
        paymentId = fixtures.insertPayment(orderId, "PENDING", "CREDIT_CARD", null, PG_ORDER_ID, FINAL_AMOUNT, twoHoursAgo);
    }

    @Test
    @DisplayName("A1 1시간 넘게 결제하지 않은 PENDING 주문은 자동 취소되고 결제 FAILED, 쿠폰 복원, 사용 포인트 1,000 환급 이력 1행이 남는다")
    void abandonedOrderIsCancelledWithBenefitsReturned() {
        cancelAbandonedOrdersUseCase.cancelAbandonedOrders();

        assertCancelledWithBenefitsReturnedOnce();
    }

    @Test
    @DisplayName("A2 승인 시도 표시(pg_provider)가 이미 커밋된 결제는 대상 조회에서 빠져 주문·결제·쿠폰·포인트가 그대로다")
    void committedPgAttemptIsNotCancelled() {
        jdbc.update("UPDATE PAYMENT SET pg_provider = 'TOSS' WHERE id = ?", paymentId);

        cancelAbandonedOrdersUseCase.cancelAbandonedOrders();

        assertUntouched();
    }

    @Test
    @DisplayName("A3 PaymentConfirmationService#recordPgAttempt를 흉내 낸 JDBC 대역이 결제→주문 행 잠금을 쥔 채 pg_provider를 기록한 사이 배치가 대상을 고르면, 배치는 결제 행 잠금을 기다렸다가 재판정에서 탈락해 아무것도 바꾸지 않는다")
    void batchYieldsToInFlightPgAttempt(CapturedOutput output) throws Exception {
        int outputStart = output.getAll().length();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection attempt = openAppUserConnection();
        Future<?> job = null;
        boolean committed = false;
        try {
            attempt.setAutoCommit(false);
            lockForUpdate(attempt, "SELECT id FROM PAYMENT WHERE id = ? FOR UPDATE", paymentId);
            lockForUpdate(attempt, "SELECT id FROM ORDERS WHERE id = ? FOR UPDATE", orderId);
            recordPgAttempt(attempt);

            job = executor.submit(() -> cancelAbandonedOrdersUseCase.cancelAbandonedOrders());
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            attempt.commit();
            committed = true;

            job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!committed) {
                rollbackQuietly(attempt);
            }
            attempt.close();
            awaitQuietly(job);
            executor.shutdownNow();
        }

        assertUntouched();
        assertThat(jdbc.queryForObject("SELECT pg_provider FROM PAYMENT WHERE id = ?", String.class, paymentId))
            .isEqualTo("TOSS");
        assertThat(jdbc.queryForObject("SELECT reconcile_next_at FROM PAYMENT WHERE id = ?", Timestamp.class, paymentId))
            .isNotNull();
        String jobOutput = output.getAll().substring(outputStart);
        assertThat(countOccurrences(jobOutput, RECHECK_SKIPPED_MARKER)).isEqualTo(1);
        assertThat(jobOutput).contains(JOB_SUMMARY_SKIPPED_ONE);
        assertThat(jobOutput).doesNotContain(JOB_FAILURE_MARKER);
    }

    @Test
    @DisplayName("A4 같은 대상에 배치 2실행이 동시에 돌아도 주문 취소와 포인트 환급은 한 번만 반영된다")
    void concurrentRunsCancelOnce(CapturedOutput output) throws Exception {
        int outputStart = output.getAll().length();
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

        assertCancelledWithBenefitsReturnedOnce();
        assertThat(output.getAll().substring(outputStart)).doesNotContain(JOB_FAILURE_MARKER);
    }

    @Test
    @DisplayName("A5 이전 PG 거절로 FAILED인 결제는 pg_provider가 있어도 대상이라 주문이 취소되고 결제는 FAILED 그대로, 환급 이력 1행이다")
    void failedPaymentWithPgProviderIsCancelled() {
        jdbc.update("UPDATE PAYMENT SET payment_status = 'FAILED', pg_provider = 'TOSS' WHERE id = ?", paymentId);

        cancelAbandonedOrdersUseCase.cancelAbandonedOrders();

        assertCancelledWithBenefitsReturnedOnce();
    }

    @Test
    @DisplayName("A6 관리자 미결제 취소 대역(PaymentCancellationService#cancelUnpaid: 결제 FOR UPDATE → 주문 FOR UPDATE → 주문 CANCELLED·쿠폰 복원·포인트 1,000 환급)이 잠금을 쥐고 미커밋인 사이 배치가 같은 주문(결제 FAILED)을 고르면, 배치는 결제 행 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 재판정에서 탈락해 환급 이력은 대역이 만든 1행뿐이고 잔액은 +1,000 한 번이다(허용 대조 A1)")
    void batchYieldsToAdminUnpaidCancel(CapturedOutput output) throws Exception {
        jdbc.update("UPDATE PAYMENT SET payment_status = 'FAILED', pg_provider = 'TOSS' WHERE id = ?", paymentId);
        int outputStart = output.getAll().length();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection admin = openAppUserConnection();
        Future<?> job = null;
        boolean committed = false;
        try {
            admin.setAutoCommit(false);
            lockForUpdate(admin, "SELECT id FROM PAYMENT WHERE order_id = ? FOR UPDATE", orderId);
            lockForUpdate(admin, "SELECT id FROM ORDERS WHERE id = ? FOR UPDATE", orderId);
            cancelUnpaidAsAdmin(admin);

            job = executor.submit(() -> cancelAbandonedOrdersUseCase.cancelAbandonedOrders());
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            admin.commit();
            committed = true;

            job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!committed) {
                rollbackQuietly(admin);
            }
            admin.close();
            awaitQuietly(job);
            executor.shutdownNow();
        }

        assertThat(orderStatus()).isEqualTo("CANCELLED");
        assertThat(paymentStatus()).isEqualTo("FAILED");
        assertThat(couponUsed()).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE + USED_POINT);
        assertThat(refundHistoryCount()).isZero();
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'REFUND'", Integer.class, memberId
        )).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT point_amount FROM POINT_HISTORY WHERE member_id = ? AND reason = ?", Integer.class, memberId, ADMIN_REFUND_REASON
        )).isEqualTo(USED_POINT);
        String jobOutput = output.getAll().substring(outputStart);
        assertThat(countOccurrences(jobOutput, RECHECK_SKIPPED_MARKER)).isEqualTo(1);
        assertThat(jobOutput).contains(JOB_SUMMARY_SKIPPED_ONE);
        assertThat(jobOutput).doesNotContain(JOB_FAILURE_MARKER);
    }

    private void runAfter(CountDownLatch start) {
        try {
            start.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        cancelAbandonedOrdersUseCase.cancelAbandonedOrders();
    }

    private void recordPgAttempt(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "UPDATE PAYMENT SET pg_provider = 'TOSS', pg_attempt_token = ?, reconcile_attempt_count = 0, "
                + "reconcile_next_at = ? WHERE id = ?"
        )) {
            statement.setString(1, UUID.randomUUID().toString());
            statement.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now().plusMinutes(10)));
            statement.setLong(3, paymentId);
            statement.executeUpdate();
        }
    }

    private void cancelUnpaidAsAdmin(Connection connection) throws SQLException {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        try (PreparedStatement order = connection.prepareStatement(
                 "UPDATE ORDERS SET order_status = 'CANCELLED', updated_at = ? WHERE id = ? AND order_status = 'PENDING'");
             PreparedStatement coupon = connection.prepareStatement(
                 "UPDATE MEMBER_COUPON SET is_used = 0, used_at = NULL, updated_at = ? WHERE id = ?");
             PreparedStatement point = connection.prepareStatement(
                 "UPDATE POINT SET available_points = available_points + ?, updated_at = ? WHERE member_id = ?");
             PreparedStatement history = connection.prepareStatement(
                 "INSERT INTO POINT_HISTORY (member_id, point_type, point_amount, reason, created_at, updated_at) "
                     + "VALUES (?, 'REFUND', ?, ?, ?, ?)")) {
            order.setTimestamp(1, now);
            order.setLong(2, orderId);
            assertThat(order.executeUpdate()).isEqualTo(1);

            coupon.setTimestamp(1, now);
            coupon.setLong(2, memberCouponId);
            assertThat(coupon.executeUpdate()).isEqualTo(1);

            point.setInt(1, USED_POINT);
            point.setTimestamp(2, now);
            point.setLong(3, memberId);
            assertThat(point.executeUpdate()).isEqualTo(1);

            history.setLong(1, memberId);
            history.setInt(2, USED_POINT);
            history.setString(3, ADMIN_REFUND_REASON);
            history.setTimestamp(4, now);
            history.setTimestamp(5, now);
            assertThat(history.executeUpdate()).isEqualTo(1);
        }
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

    private static void lockForUpdate(Connection connection, String sql, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.executeQuery().close();
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitQuietly(Future<?> job) {
        if (job == null) {
            return;
        }
        try {
            job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private void assertCancelledWithBenefitsReturnedOnce() {
        assertThat(orderStatus()).isEqualTo("CANCELLED");
        assertThat(paymentStatus()).isEqualTo("FAILED");
        assertThat(couponUsed()).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE + USED_POINT);
        assertThat(refundHistoryCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT point_amount FROM POINT_HISTORY WHERE member_id = ? AND reason = ?", Integer.class, memberId, REFUND_REASON
        )).isEqualTo(USED_POINT);
    }

    private void assertUntouched() {
        assertThat(orderStatus()).isEqualTo("PENDING");
        assertThat(paymentStatus()).isEqualTo("PENDING");
        assertThat(couponUsed()).isTrue();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE);
        assertThat(refundHistoryCount()).isZero();
    }

    private String orderStatus() {
        return jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
    }

    private String paymentStatus() {
        return jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, paymentId);
    }

    private boolean couponUsed() {
        return Boolean.TRUE.equals(
            jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId)
        );
    }

    private int pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private int refundHistoryCount() {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ? AND reason = ?", Integer.class, memberId, REFUND_REASON
        );
    }
}
