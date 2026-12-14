package com.tastyhouse.application.payment.listener;

import java.time.LocalDateTime;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.tastyhouse.domain.payment.event.PaymentBenefitSettlementRetryRequestedEvent;
import com.tastyhouse.domain.payment.event.PaymentCancelledEvent;
import com.tastyhouse.domain.payment.event.PaymentCompletedEvent;
import com.tastyhouse.domain.payment.event.RefundRequestedEvent;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.coupon.service.CouponIssueService;
import com.tastyhouse.application.payment.service.PaymentBenefitSettlementService;
import com.tastyhouse.application.payment.service.PaymentConfirmationService;
import com.tastyhouse.application.point.service.PointLedgerService;

@Component
class PaymentEventListener {

    private static final Logger log = LoggerFactory.getLogger(PaymentEventListener.class);

    private final PointLedgerService pointLedgerService;
    private final PaymentConfirmationService paymentConfirmationService;
    private final CouponIssueService couponIssueService;
    private final PaymentBenefitSettlementService paymentBenefitSettlementService;

    public PaymentEventListener(
        PointLedgerService pointLedgerService,
        PaymentConfirmationService paymentConfirmationService,
        CouponIssueService couponIssueService,
        PaymentBenefitSettlementService paymentBenefitSettlementService
    ) {
        this.pointLedgerService = pointLedgerService;
        this.paymentConfirmationService = paymentConfirmationService;
        this.couponIssueService = couponIssueService;
        this.paymentBenefitSettlementService = paymentBenefitSettlementService;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentCompleted(PaymentCompletedEvent event) {
        if (!event.isOnSitePayment()) {
            return;
        }
        settleOnSiteEarn(event.paymentId());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentCancelled(PaymentCancelledEvent event) {
        settleCancellation(event.paymentId());
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSettlementRetryRequested(PaymentBenefitSettlementRetryRequestedEvent event) {
        switch (event.type()) {
            case ON_SITE_EARN -> settleOnSiteEarn(event.paymentId());
            case CANCELLATION -> settleCancellation(event.paymentId());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRefundRequested(RefundRequestedEvent event) {
        log.info("환불 요청 접수 — refundId={}, paymentId={}, memberId={}, refundAmount={}, refundReason={}, requestedAt={}",
            event.refundId().value(),
            event.paymentId().value(),
            event.memberId().value(),
            event.refundAmount().value(),
            event.refundReason(),
            event.requestedAt()
        );
    }

    private void settleOnSiteEarn(PaymentId paymentId) {
        Optional<PaymentBenefitSettlement> pending =
            paymentBenefitSettlementService.lockPending(paymentId, PaymentBenefitSettlementType.ON_SITE_EARN);
        if (pending.isEmpty()) {
            return;
        }
        PaymentBenefitSettlement settlement = pending.get();

        pointLedgerService.earnPoints(
            settlement.getMemberId(),
            settlement.getEarnedPoint(),
            "현장 현금 결제 적립 (" + paymentConfirmationService.earnRate() + "%)"
        );
        log.info("현장 결제 포인트 적립 — paymentId={}, memberId={}, earnedPoint={}",
            paymentId.value(), settlement.getMemberId().value(), settlement.getEarnedPoint());

        paymentBenefitSettlementService.complete(settlement, LocalDateTime.now());
    }

    private void settleCancellation(PaymentId paymentId) {
        Optional<PaymentBenefitSettlement> pending =
            paymentBenefitSettlementService.lockPending(paymentId, PaymentBenefitSettlementType.CANCELLATION);
        if (pending.isEmpty()) {
            return;
        }
        PaymentBenefitSettlement settlement = pending.get();
        LocalDateTime now = LocalDateTime.now();

        boolean reclaimEarned = settlement.getEarnedPoint() > 0 && shouldReclaimEarned(paymentId, now);

        if (settlement.getMemberCouponId() != null) {
            couponIssueService.restoreCoupon(settlement.getMemberCouponId());
            log.info("결제 취소 쿠폰 복원 — paymentId={}, memberId={}, memberCouponId={}",
                paymentId.value(), settlement.getMemberId().value(), settlement.getMemberCouponId().value());
        }

        if (settlement.getUsedPoint() > 0) {
            pointLedgerService.refundPoints(settlement.getMemberId(), settlement.getUsedPoint());
            log.info("결제 취소 포인트 환급 — paymentId={}, memberId={}, usedPoint={}",
                paymentId.value(), settlement.getMemberId().value(), settlement.getUsedPoint());
        }

        if (reclaimEarned) {
            pointLedgerService.reclaimEarnedPoints(settlement.getMemberId(), settlement.getEarnedPoint());
            log.info("결제 취소 적립 포인트 회수 — paymentId={}, memberId={}, earnedPoint={}",
                paymentId.value(), settlement.getMemberId().value(), settlement.getEarnedPoint());
        }

        paymentBenefitSettlementService.complete(settlement, now);
    }

    private boolean shouldReclaimEarned(PaymentId paymentId, LocalDateTime now) {
        Optional<PaymentBenefitSettlement> earn =
            paymentBenefitSettlementService.lock(paymentId, PaymentBenefitSettlementType.ON_SITE_EARN);
        if (earn.isPresent() && earn.get().getStatus() == PaymentBenefitSettlementStatus.PENDING) {
            paymentBenefitSettlementService.voidEarn(earn.get(), now);
            log.info("결제 취소 시 미적립 현장 결제 적립 무효화(회수 생략) — paymentId={}, earnedPoint={}",
                paymentId.value(), earn.get().getEarnedPoint());
            return false;
        }
        return true;
    }
}
