package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.domain.payment.model.PaymentCancellationTarget;
import com.tastyhouse.domain.payment.vo.PaymentId;

@Component
class PaymentCancellationExecutor {

    private final PaymentCancellationService paymentCancellationService;

    public PaymentCancellationExecutor(PaymentCancellationService paymentCancellationService) {
        this.paymentCancellationService = paymentCancellationService;
    }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public PaymentCancellationTarget prepareInNewTx(PaymentCancellationActor actor, PaymentId paymentId) {
        return paymentCancellationService.prepareCancellation(actor, paymentId);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PaymentCancelCode applyInNewTx(
        PaymentCancellationActor actor,
        PaymentId paymentId,
        String cancelReason,
        boolean pgCancelRequiredAtPrepare
    ) {
        return paymentCancellationService.applyCancellation(actor, paymentId, cancelReason, pgCancelRequiredAtPrepare);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public Optional<LocalDateTime> claimInNewTx(PaymentId paymentId, LocalDateTime now) {
        return paymentCancellationService.claimCancellation(paymentId, now);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void releaseClaimInNewTx(PaymentId paymentId, LocalDateTime claimedUntil) {
        paymentCancellationService.releaseCancellationClaim(paymentId, claimedUntil);
    }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public boolean isPaymentCancelledInNewTx(PaymentId paymentId) {
        return paymentCancellationService.isPaymentCancelled(paymentId);
    }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public AdminCancellationPlan prepareByOrderInNewTx(OrderId orderId) {
        return paymentCancellationService.prepareByOrder(orderId);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PaymentCancelCode cancelUnpaidInNewTx(OrderId orderId) {
        return paymentCancellationService.cancelUnpaid(orderId);
    }
}
