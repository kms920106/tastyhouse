package com.tastyhouse.crossapp.payment;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import com.tastyhouse.crossapp.support.ApiResult;
import com.tastyhouse.crossapp.support.CrossAppIntegrationSupport;
import com.tastyhouse.crossapp.support.FakeTossCancelRequest;

import static org.assertj.core.api.Assertions.assertThat;

class MemberAdminConcurrentCancelIntegrationTest extends CrossAppIntegrationSupport {

    private static final String PG_TID = "crossapp-cancel-payment-key";
    private static final String PG_ORDER_ID = "crossapp-cancel-pg-order-1";
    private static final int PRODUCT_AMOUNT = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int USED_POINT = 500;
    private static final int PAID_AMOUNT = PRODUCT_AMOUNT - COUPON_DISCOUNT - USED_POINT;
    private static final int EARNED_POINT = 200;
    private static final int STARTING_BALANCE_WITH_EARN = 700;
    private static final int STARTING_BALANCE_WITHOUT_EARN = 500;
    private static final int BALANCE_AFTER_CANCEL = 1_000;
    private static final String REFUND_REASON = "결제 취소 환불";
    private static final String RECLAIM_REASON = "결제 취소 적립금 회수";
    private static final Set<String> ADMIN_LOSER_CODES =
        Set.of("ORDER_ALREADY_CANCELLED", "ORDER_CANCEL_CONFLICT", "PAYMENT_CANCEL_UNCONFIRMED");
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final Duration ENTER_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration SETTLEMENT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration LOG_TIMEOUT = Duration.ofSeconds(5);
    private static final String PG_DB_MISMATCH_MARKER = "PG_DB_MISMATCH";

    private long memberCouponId;
    private long orderId;
    private long paymentId;

    @RepeatedTest(5)
    @DisplayName("C1 회원과 관리자가 같은 토스 결제를 동시에 취소하면 승자는 정확히 1이고 진 쪽은 허용된 응답이며 토스 취소·쿠폰 복원·포인트 환급·적립 회수(회수 분기를 밟기 위한 픽스처 가정 earned_point=200)·정산 행이 한 번만 반영된다")
    void concurrentMemberAndAdminCancelAppliesOnce() throws Exception {
        seedConfirmedTossPayment("CROSSAPP-C1");

        List<ApiResult> results = runConcurrently(
            () -> api.memberCancel(paymentId),
            () -> api.adminCancel(orderId)
        );

        assertExactlyOneWinner(results.get(0), results.get(1));
        assertCancelledOnce();
    }

    @Test
    @DisplayName("C2 회원 취소가 토스 취소를 진행하는 동안 관리자가 취소하면 관리자는 409 PAYMENT_CANCEL_UNCONFIRMED이고 토스 취소 1회·조회 0회이며 회원은 SUCCESS로 끝나고 혜택은 한 번만 반환된다")
    void adminCancelWhileMemberInTossIsRejectedByClaim() throws Exception {
        seedConfirmedTossPayment("CROSSAPP-C2");
        fakeToss.holdCancel();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ApiResult> member = executor.submit(() -> api.memberCancel(paymentId));
            assertThat(fakeToss.awaitCancelEntered(ENTER_TIMEOUT)).isTrue();

            ApiResult admin = api.adminCancel(orderId);

            assertThat(admin.status()).as(admin.toString()).isEqualTo(409);
            assertThat(admin.code()).isEqualTo("PAYMENT_CANCEL_UNCONFIRMED");
            assertThat(fakeToss.cancelRequests()).hasSize(1);
            assertThat(fakeToss.lookupCount()).isZero();

            fakeToss.releaseCancel();
            ApiResult memberResult = member.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            assertThat(memberResult.status()).as(memberResult.toString()).isEqualTo(200);
            assertThat(memberResult.code()).isEqualTo("SUCCESS");
        } finally {
            fakeToss.releaseCancel();
            executor.shutdownNow();
        }
        assertCancelledOnce();
    }

    @Test
    @DisplayName("C3 관리자 취소가 토스 취소를 진행하는 동안 회원이 취소하면 회원은 409 PAYMENT_CANCEL_UNCONFIRMED이고 토스 취소 1회·조회 0회이며 관리자는 200으로 끝나고 혜택은 한 번만 반환된다")
    void memberCancelWhileAdminInTossIsRejectedByClaim() throws Exception {
        seedConfirmedTossPayment("CROSSAPP-C3");
        fakeToss.holdCancel();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ApiResult> admin = executor.submit(() -> api.adminCancel(orderId));
            assertThat(fakeToss.awaitCancelEntered(ENTER_TIMEOUT)).isTrue();

            ApiResult member = api.memberCancel(paymentId);

            assertThat(member.status()).as(member.toString()).isEqualTo(409);
            assertThat(member.code()).isEqualTo("PAYMENT_CANCEL_UNCONFIRMED");
            assertThat(fakeToss.cancelRequests()).hasSize(1);
            assertThat(fakeToss.lookupCount()).isZero();

            fakeToss.releaseCancel();
            ApiResult adminResult = admin.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            assertThat(adminResult.status()).as(adminResult.toString()).isEqualTo(200);
        } finally {
            fakeToss.releaseCancel();
            executor.shutdownNow();
        }
        assertCancelledOnce();
    }

    @Test
    @DisplayName("C4 회원 취소가 200 SUCCESS로 끝난 뒤 관리자가 취소하면 409 ORDER_ALREADY_CANCELLED이고 토스 취소는 1회이며 혜택은 한 번만 반환된다")
    void adminCancelAfterMemberCancelIsRejected() throws Exception {
        seedConfirmedTossPayment("CROSSAPP-C4");

        ApiResult member = api.memberCancel(paymentId);
        ApiResult admin = api.adminCancel(orderId);

        assertThat(member.status()).as(member.toString()).isEqualTo(200);
        assertThat(member.code()).isEqualTo("SUCCESS");
        assertThat(admin.status()).as(admin.toString()).isEqualTo(409);
        assertThat(admin.code()).isEqualTo("ORDER_ALREADY_CANCELLED");
        assertCancelledOnce();
    }

    @Test
    @DisplayName("C5 관리자 취소가 200으로 끝난 뒤 회원이 취소하면 200 ALREADY_CANCELLED이고 토스 취소는 1회이며 혜택은 한 번만 반환된다")
    void memberCancelAfterAdminCancelReturnsAlreadyCancelled() throws Exception {
        seedConfirmedTossPayment("CROSSAPP-C5");

        ApiResult admin = api.adminCancel(orderId);
        ApiResult member = api.memberCancel(paymentId);

        assertThat(admin.status()).as(admin.toString()).isEqualTo(200);
        assertThat(member.status()).as(member.toString()).isEqualTo(200);
        assertThat(member.code()).isEqualTo("ALREADY_CANCELLED");
        assertCancelledOnce();
    }

    @Test
    @DisplayName("C6 PG를 부르지 않는 미결제 결제를 회원과 관리자가 동시에 취소하면 승자는 정확히 1이고 토스 요청 0회·쿠폰 복원·포인트 환급·정산 행이 한 번만 반영되며 적립 회수는 없다")
    void concurrentCancelOfPendingPaymentAppliesOnceWithoutToss() throws Exception {
        long couponId = fixtures.insertAmountCoupon("교차 앱 C6 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUsedMemberCoupon(memberId, couponId);
        fixtures.insertPoint(memberId, STARTING_BALANCE_WITHOUT_EARN);
        fixtures.insertPointUseHistory(memberId, USED_POINT);
        orderId = fixtures.insertDiscountedOrder(
            memberId, shopId, "CROSSAPP-C6", "PENDING",
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, USED_POINT, 0
        );
        paymentId = fixtures.insertPendingCardPayment(orderId, "crossapp-pending-pg-order-6", PAID_AMOUNT);

        List<ApiResult> results = runConcurrently(
            () -> api.memberCancel(paymentId),
            () -> api.adminCancel(orderId)
        );

        assertExactlyOneWinner(results.get(0), results.get(1));
        fixtures.awaitSettlementCompleted(paymentId, SETTLEMENT_TIMEOUT);
        assertThat(fakeToss.cancelRequests()).isEmpty();
        assertThat(fakeToss.lookupCount()).isZero();
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("CANCELLED");
        assertThat(fixtures.orderStatus(orderId)).isEqualTo("CANCELLED");
        assertThat(fixtures.couponUsed(memberCouponId)).isFalse();
        assertThat(fixtures.pointBalance(memberId)).isEqualTo(BALANCE_AFTER_CANCEL);
        assertThat(fixtures.pointHistoryAmounts(memberId, "REFUND", REFUND_REASON)).containsExactly(USED_POINT);
        assertThat(fixtures.pointHistoryAmounts(memberId, "USE", RECLAIM_REASON)).isEmpty();
        assertSingleCompletedCancellationSettlement();
    }

    @Test
    @DisplayName("C7 회원 취소가 토스 취소 응답을 기다리는 동안 관리자가 주문을 PREPARING으로 바꾸면 관리자는 200이고, 회원은 재판정에서 200 ALREADY_PREPARING·토스 취소 1회·web 로그 PG_DB_MISMATCH 1회 증가이며 결제 COMPLETED·주문 PREPARING·쿠폰·포인트 그대로·정산 0행이다(현행 결함 고정, 허용 대조 C1)")
    void adminStartsPreparingWhileMemberInTossLeavesPgDbMismatch() throws Exception {
        seedConfirmedTossPayment("CROSSAPP-C7");
        int mismatchBefore = webApp.countLogOccurrences(PG_DB_MISMATCH_MARKER);
        fakeToss.holdCancel();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ApiResult> member = executor.submit(() -> api.memberCancel(paymentId));
            assertThat(fakeToss.awaitCancelEntered(ENTER_TIMEOUT)).isTrue();

            ApiResult admin = api.adminChangeStatus(orderId, "PREPARING");

            assertThat(admin.status()).as(admin.toString()).isEqualTo(200);

            fakeToss.releaseCancel();
            ApiResult memberResult = member.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS);
            assertThat(memberResult.status()).as(memberResult.toString()).isEqualTo(200);
            assertThat(memberResult.code()).isEqualTo("ALREADY_PREPARING");
        } finally {
            fakeToss.releaseCancel();
            executor.shutdownNow();
        }

        assertThat(awaitLogCount(PG_DB_MISMATCH_MARKER, mismatchBefore + 1)).isEqualTo(mismatchBefore + 1);
        List<FakeTossCancelRequest> cancels = fakeToss.cancelRequests();
        assertThat(cancels).hasSize(1);
        assertThat(cancels.get(0).paymentKey()).isEqualTo(PG_TID);
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("COMPLETED");
        assertThat(fixtures.orderStatus(orderId)).isEqualTo("PREPARING");
        assertThat(fixtures.couponUsed(memberCouponId)).isTrue();
        assertThat(fixtures.pointBalance(memberId)).isEqualTo(STARTING_BALANCE_WITH_EARN);
        assertThat(fixtures.pointHistoryAmounts(memberId, "REFUND", REFUND_REASON)).isEmpty();
        assertThat(fixtures.pointHistoryAmounts(memberId, "USE", RECLAIM_REASON)).isEmpty();
        assertThat(fixtures.settlements(paymentId)).isEmpty();
    }

    private int awaitLogCount(String marker, int expected) throws InterruptedException {
        long deadline = System.nanoTime() + LOG_TIMEOUT.toNanos();
        int count = webApp.countLogOccurrences(marker);
        while (count < expected && System.nanoTime() < deadline) {
            Thread.sleep(100);
            count = webApp.countLogOccurrences(marker);
        }
        return count;
    }

    private void seedConfirmedTossPayment(String orderNumber) {
        long couponId = fixtures.insertAmountCoupon("교차 앱 취소 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUsedMemberCoupon(memberId, couponId);
        fixtures.insertPoint(memberId, STARTING_BALANCE_WITH_EARN);
        fixtures.insertPointUseHistory(memberId, USED_POINT);
        orderId = fixtures.insertDiscountedOrder(
            memberId, shopId, orderNumber, "CONFIRMED",
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, USED_POINT, EARNED_POINT
        );
        paymentId = fixtures.insertCompletedTossPayment(orderId, PG_TID, PG_ORDER_ID, PAID_AMOUNT);
        fakeToss.registerPayment(PG_TID, PG_ORDER_ID, PAID_AMOUNT);
    }

    private void assertExactlyOneWinner(ApiResult member, ApiResult admin) {
        boolean memberWon = member.isOk() && "SUCCESS".equals(member.code());
        boolean adminWon = admin.isOk();
        assertThat(memberWon ^ adminWon)
            .as("승자는 정확히 하나여야 한다. member=%s admin=%s", member, admin)
            .isTrue();
        if (adminWon) {
            assertMemberLoser(member);
        } else {
            assertAdminLoser(admin);
        }
    }

    private void assertMemberLoser(ApiResult member) {
        if (member.isOk()) {
            assertThat(member.code()).as(member.toString()).isEqualTo("ALREADY_CANCELLED");
            return;
        }
        assertThat(member.status()).as(member.toString()).isEqualTo(409);
        assertThat(member.code()).isEqualTo("PAYMENT_CANCEL_UNCONFIRMED");
    }

    private void assertAdminLoser(ApiResult admin) {
        assertThat(admin.status()).as(admin.toString()).isEqualTo(409);
        assertThat(admin.code()).isIn(ADMIN_LOSER_CODES);
    }

    private void assertCancelledOnce() throws InterruptedException {
        fixtures.awaitSettlementCompleted(paymentId, SETTLEMENT_TIMEOUT);
        List<FakeTossCancelRequest> cancels = fakeToss.cancelRequests();
        assertThat(cancels).hasSize(1);
        assertThat(cancels.get(0).paymentKey()).isEqualTo(PG_TID);
        assertThat(cancels.get(0).refundableAmount()).isEqualTo(PAID_AMOUNT);
        assertThat(fixtures.paymentStatus(paymentId)).isEqualTo("CANCELLED");
        assertThat(fixtures.orderStatus(orderId)).isEqualTo("CANCELLED");
        assertThat(fixtures.couponUsed(memberCouponId)).isFalse();
        assertThat(fixtures.pointBalance(memberId)).isEqualTo(BALANCE_AFTER_CANCEL);
        assertThat(fixtures.pointHistoryAmounts(memberId, "REFUND", REFUND_REASON)).containsExactly(USED_POINT);
        assertThat(fixtures.pointHistoryAmounts(memberId, "USE", RECLAIM_REASON)).containsExactly(-EARNED_POINT);
        assertSingleCompletedCancellationSettlement();
    }

    private void assertSingleCompletedCancellationSettlement() {
        List<Map<String, Object>> settlements = fixtures.settlements(paymentId);
        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0))
            .containsEntry("settlement_type", "CANCELLATION")
            .containsEntry("status", "COMPLETED");
        assertThat(settlements.get(0).get("settled_at")).isNotNull();
    }

    private static List<ApiResult> runConcurrently(Callable<ApiResult> first, Callable<ApiResult> second)
        throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<ApiResult> firstResult = executor.submit(() -> {
                start.await();
                return first.call();
            });
            Future<ApiResult> secondResult = executor.submit(() -> {
                start.await();
                return second.call();
            });
            start.countDown();
            return List.of(
                firstResult.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS),
                secondResult.get(TIMEOUT.toSeconds(), TimeUnit.SECONDS)
            );
        } finally {
            executor.shutdownNow();
        }
    }
}
