package com.tastyhouse.application.payment.listener;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.event.PaymentBenefitSettlementRetryRequestedEvent;
import com.tastyhouse.domain.payment.event.PaymentCancelledEvent;
import com.tastyhouse.domain.payment.event.PaymentCompletedEvent;
import com.tastyhouse.domain.payment.event.RefundRequestedEvent;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.model.PaymentMethod;
import com.tastyhouse.domain.payment.vo.Amount;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.domain.payment.vo.PaymentRefundId;
import com.tastyhouse.application.coupon.service.CouponIssueService;
import com.tastyhouse.application.payment.service.PaymentBenefitSettlementService;
import com.tastyhouse.application.payment.service.PaymentConfirmationService;
import com.tastyhouse.application.point.service.PointLedgerService;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentEventListenerTest {

    private static final PaymentId PAYMENT_ID = PaymentId.of(502L);
    private static final MemberId MEMBER_ID = MemberId.of(501L);
    private static final MemberCouponId MEMBER_COUPON_ID = MemberCouponId.of(504L);

    private final PointLedgerService pointLedgerService = mock(PointLedgerService.class);
    private final PaymentConfirmationService paymentConfirmationService = mock(PaymentConfirmationService.class);
    private final CouponIssueService couponIssueService = mock(CouponIssueService.class);
    private final PaymentBenefitSettlementService settlementService = mock(PaymentBenefitSettlementService.class);

    private final PaymentEventListener listener =
        new PaymentEventListener(pointLedgerService, paymentConfirmationService, couponIssueService, settlementService);

    @Nested
    @DisplayName("현장 결제 적립 정산")
    class OnSiteEarn {

        @Test
        @DisplayName("PENDING 적립 행의 스냅샷 적립액과 적립률 문구로 적립한 뒤 같은 트랜잭션에서 완료로 표시한다")
        void earnsSnapshotPointsThenCompletes() {
            PaymentBenefitSettlement earn = onSiteEarn(PaymentBenefitSettlementStatus.PENDING, 1200);
            givenPending(PaymentBenefitSettlementType.ON_SITE_EARN, earn);
            when(paymentConfirmationService.earnRate()).thenReturn(10);

            listener.onPaymentCompleted(completedEvent(true));

            InOrder ordered = inOrder(settlementService, pointLedgerService);
            ordered.verify(settlementService).lockPending(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN);
            ordered.verify(pointLedgerService).earnPoints(MEMBER_ID, 1200, "현장 현금 결제 적립 (10%)");
            ordered.verify(settlementService).complete(eq(earn), any(LocalDateTime.class));
        }

        @Test
        @DisplayName("적립이 예외로 끝나면 완료로 표시하지 않는다(정산 행은 PENDING으로 남아 batch가 재처리)")
        void doesNotCompleteWhenEarnFails() {
            givenPending(PaymentBenefitSettlementType.ON_SITE_EARN, onSiteEarn(PaymentBenefitSettlementStatus.PENDING, 1200));
            when(paymentConfirmationService.earnRate()).thenReturn(10);
            doThrow(new IllegalStateException("lock timeout"))
                .when(pointLedgerService).earnPoints(any(MemberId.class), anyInt(), any(String.class));

            assertThatThrownBy(() -> listener.onPaymentCompleted(completedEvent(true)))
                .isInstanceOf(IllegalStateException.class);

            verify(settlementService, never()).complete(any(), any());
        }

        @Test
        @DisplayName("적립 행이 이미 완료·무효 처리됐으면(lockPending 빈 값) 아무것도 하지 않는다")
        void doesNothingWhenAlreadySettled() {
            givenPending(PaymentBenefitSettlementType.ON_SITE_EARN, null);

            listener.onPaymentCompleted(completedEvent(true));

            verifyNoInteractions(pointLedgerService);
            verify(settlementService, never()).complete(any(), any());
        }

        @Test
        @DisplayName("PG 결제 완료면 정산 행을 조회하지도 적립하지도 않는다")
        void doesNothingForPgPayment() {
            listener.onPaymentCompleted(completedEvent(false));

            verifyNoInteractions(pointLedgerService, paymentConfirmationService, settlementService);
        }

        @Test
        @DisplayName("재처리 이벤트(ON_SITE_EARN)도 같은 적립 정산 경로를 탄다")
        void retryEventTakesSamePath() {
            PaymentBenefitSettlement earn = onSiteEarn(PaymentBenefitSettlementStatus.PENDING, 1200);
            givenPending(PaymentBenefitSettlementType.ON_SITE_EARN, earn);
            when(paymentConfirmationService.earnRate()).thenReturn(10);

            listener.onSettlementRetryRequested(
                new PaymentBenefitSettlementRetryRequestedEvent(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN)
            );

            verify(pointLedgerService).earnPoints(MEMBER_ID, 1200, "현장 현금 결제 적립 (10%)");
            verify(settlementService).complete(eq(earn), any(LocalDateTime.class));
            verify(settlementService, never()).lockPending(PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION);
        }
    }

    @Nested
    @DisplayName("결제 취소 정산")
    class Cancellation {

        @Test
        @DisplayName("취소 행 → 적립 행 → 쿠폰 복원 → 사용 포인트 환급 → 적립 회수 → 완료 표시 순서로 처리한다")
        void settlesInLockOrder() {
            PaymentBenefitSettlement cancellation = cancellation(MEMBER_COUPON_ID, 500, 300);
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation);
            givenEarnRow(onSiteEarn(PaymentBenefitSettlementStatus.COMPLETED, 300));

            listener.onPaymentCancelled(cancelledEvent());

            InOrder ordered = inOrder(settlementService, couponIssueService, pointLedgerService);
            ordered.verify(settlementService).lockPending(PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION);
            ordered.verify(settlementService).lock(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN);
            ordered.verify(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
            ordered.verify(pointLedgerService).refundPoints(MEMBER_ID, 500);
            ordered.verify(pointLedgerService).reclaimEarnedPoints(MEMBER_ID, 300);
            ordered.verify(settlementService).complete(eq(cancellation), any(LocalDateTime.class));
            verify(settlementService, never()).voidEarn(any(), any());
        }

        @Test
        @DisplayName("쿠폰 복원이 예외로 끝나면 완료로 표시하지 않는다")
        void doesNotCompleteWhenCouponRestoreFails() {
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation(MEMBER_COUPON_ID, 500, 300));
            givenEarnRow(onSiteEarn(PaymentBenefitSettlementStatus.COMPLETED, 300));
            doThrow(new IllegalStateException("deadlock")).when(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);

            assertThatThrownBy(() -> listener.onPaymentCancelled(cancelledEvent()))
                .isInstanceOf(IllegalStateException.class);

            verify(settlementService, never()).complete(any(), any());
        }

        @Test
        @DisplayName("사용 포인트 환급이 예외로 끝나면 완료로 표시하지 않는다")
        void doesNotCompleteWhenRefundFails() {
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation(MEMBER_COUPON_ID, 500, 300));
            givenEarnRow(onSiteEarn(PaymentBenefitSettlementStatus.COMPLETED, 300));
            doThrow(new IllegalStateException("lock timeout")).when(pointLedgerService).refundPoints(MEMBER_ID, 500);

            assertThatThrownBy(() -> listener.onPaymentCancelled(cancelledEvent()))
                .isInstanceOf(IllegalStateException.class);

            verify(settlementService, never()).complete(any(), any());
        }

        @Test
        @DisplayName("적립 회수가 예외로 끝나면 완료로 표시하지 않는다")
        void doesNotCompleteWhenReclaimFails() {
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation(MEMBER_COUPON_ID, 500, 300));
            givenEarnRow(onSiteEarn(PaymentBenefitSettlementStatus.COMPLETED, 300));
            doThrow(new IllegalStateException("lock timeout")).when(pointLedgerService).reclaimEarnedPoints(MEMBER_ID, 300);

            assertThatThrownBy(() -> listener.onPaymentCancelled(cancelledEvent()))
                .isInstanceOf(IllegalStateException.class);

            verify(settlementService, never()).complete(any(), any());
        }

        @Test
        @DisplayName("취소 행이 이미 완료됐거나 없으면(lockPending 빈 값) 아무것도 하지 않는다")
        void doesNothingWhenAlreadySettled() {
            givenPending(PaymentBenefitSettlementType.CANCELLATION, null);

            listener.onPaymentCancelled(cancelledEvent());

            verifyNoInteractions(couponIssueService, pointLedgerService);
            verify(settlementService, never()).lock(any(), any());
            verify(settlementService, never()).complete(any(), any());
        }

        @Test
        @DisplayName("적립 행이 아직 PENDING(적립 미수행)이면 적립 행을 무효 처리하고 회수하지 않는다")
        void voidsPendingEarnInsteadOfReclaiming() {
            PaymentBenefitSettlement cancellation = cancellation(null, 0, 300);
            PaymentBenefitSettlement earn = onSiteEarn(PaymentBenefitSettlementStatus.PENDING, 300);
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation);
            givenEarnRow(earn);

            listener.onPaymentCancelled(cancelledEvent());

            verify(settlementService).voidEarn(eq(earn), any(LocalDateTime.class));
            verify(pointLedgerService, never()).reclaimEarnedPoints(any(MemberId.class), anyInt());
            verify(settlementService).complete(eq(cancellation), any(LocalDateTime.class));
        }

        @Test
        @DisplayName("적립 행이 없으면(배포 전 결제) 회수 대상으로 보고 회수한다")
        void reclaimsWhenEarnRowMissing() {
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation(null, 0, 300));
            givenEarnRow(null);

            listener.onPaymentCancelled(cancelledEvent());

            verify(pointLedgerService).reclaimEarnedPoints(MEMBER_ID, 300);
            verify(settlementService, never()).voidEarn(any(), any());
        }

        @Test
        @DisplayName("스냅샷 적립 포인트가 0(PG 결제)이면 적립 행을 잠금 조회하지 않고 회수도 하지 않는다")
        void skipsEarnRowLookupWhenNothingEarned() {
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation(MEMBER_COUPON_ID, 500, 0));

            listener.onPaymentCancelled(cancelledEvent());

            verify(settlementService, never()).lock(any(), any());
            verify(pointLedgerService, never()).reclaimEarnedPoints(any(MemberId.class), anyInt());
            verify(pointLedgerService).refundPoints(MEMBER_ID, 500);
        }

        @Test
        @DisplayName("쿠폰이 없고 사용 포인트가 0이면 쿠폰 복원·환급을 호출하지 않는다")
        void skipsCouponAndRefundWhenNothingUsed() {
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation(null, 0, 0));

            listener.onPaymentCancelled(cancelledEvent());

            verifyNoInteractions(couponIssueService, pointLedgerService);
            verify(settlementService).complete(any(PaymentBenefitSettlement.class), any(LocalDateTime.class));
        }

        @Test
        @DisplayName("재처리 이벤트(CANCELLATION)도 같은 취소 정산 경로를 탄다")
        void retryEventTakesSamePath() {
            PaymentBenefitSettlement cancellation = cancellation(MEMBER_COUPON_ID, 500, 0);
            givenPending(PaymentBenefitSettlementType.CANCELLATION, cancellation);

            listener.onSettlementRetryRequested(
                new PaymentBenefitSettlementRetryRequestedEvent(PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION)
            );

            verify(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
            verify(pointLedgerService).refundPoints(MEMBER_ID, 500);
            verify(settlementService).complete(eq(cancellation), any(LocalDateTime.class));
            verify(settlementService, never()).lockPending(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN);
        }
    }

    @Nested
    @DisplayName("환불 요청 접수")
    class RefundRequested {

        @Test
        @DisplayName("접수 사실만 남기고 포인트는 건드리지 않는다 — 정산은 취소 확정 시점의 몫이다")
        void doesNotTouchPoints() {
            RefundRequestedEvent event = new RefundRequestedEvent(
                PaymentRefundId.of(601L),
                PaymentId.of(602L),
                MemberId.of(603L),
                new Amount(8000),
                "메뉴 누락",
                LocalDateTime.of(2026, 4, 14, 11, 0)
            );

            listener.onRefundRequested(event);

            verifyNoInteractions(pointLedgerService, paymentConfirmationService, settlementService);
        }
    }

    private void givenPending(PaymentBenefitSettlementType type, PaymentBenefitSettlement settlement) {
        when(settlementService.lockPending(PAYMENT_ID, type)).thenReturn(Optional.ofNullable(settlement));
    }

    private void givenEarnRow(PaymentBenefitSettlement earn) {
        when(settlementService.lock(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN)).thenReturn(Optional.ofNullable(earn));
    }

    private static PaymentBenefitSettlement cancellation(MemberCouponId memberCouponId, int usedPoint, int earnedPoint) {
        return PaymentBenefitSettlement.reconstitute(
            1L, PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION, PaymentBenefitSettlementStatus.PENDING,
            MEMBER_ID, memberCouponId, usedPoint, earnedPoint, null, LocalDateTime.of(2026, 4, 13, 9, 15)
        );
    }

    private static PaymentBenefitSettlement onSiteEarn(PaymentBenefitSettlementStatus status, int earnedPoint) {
        return PaymentBenefitSettlement.reconstitute(
            2L, PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN, status,
            MEMBER_ID, null, 0, earnedPoint, null, LocalDateTime.of(2026, 4, 12, 19, 30)
        );
    }

    private static PaymentCompletedEvent completedEvent(boolean onSitePayment) {
        return new PaymentCompletedEvent(
            PAYMENT_ID,
            OrderId.of(503L),
            MEMBER_ID,
            new Amount(12000),
            onSitePayment ? PaymentMethod.CASH_ON_SITE : PaymentMethod.CREDIT_CARD,
            onSitePayment,
            LocalDateTime.of(2026, 4, 12, 19, 30)
        );
    }

    private static PaymentCancelledEvent cancelledEvent() {
        return new PaymentCancelledEvent(
            PAYMENT_ID,
            OrderId.of(503L),
            MEMBER_ID,
            500,
            300,
            MEMBER_COUPON_ID,
            "단순 변심",
            LocalDateTime.of(2026, 4, 13, 9, 15)
        );
    }
}
