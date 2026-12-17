package com.tastyhouse.application.payment.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PgProvider;
import com.tastyhouse.application.payment.port.out.PgConfirmResult;

@Component
class PaymentConfirmationExecutor {

    private final PaymentConfirmationService paymentConfirmationService;

    public PaymentConfirmationExecutor(PaymentConfirmationService paymentConfirmationService) {
        this.paymentConfirmationService = paymentConfirmationService;
    }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public PgConfirmationTarget prepareInNewTx(MemberId memberId, String pgOrderId, int amount) {
        return paymentConfirmationService.preparePgConfirmation(memberId, pgOrderId, amount);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PgConfirmAttempt recordPgAttemptInNewTx(String pgOrderId, PgProvider pgProvider) {
        return paymentConfirmationService.recordPgAttempt(pgOrderId, pgProvider);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PgReconcileResult applyInNewTx(
        MemberId memberId, PgProvider pgProvider, String pgOrderId, PgConfirmResult result
    ) {
        return paymentConfirmationService.applyPgConfirmation(memberId, pgProvider, pgOrderId, result);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PgReconcileResult reconcileApprovedInNewTx(String pgOrderId, PgProvider pgProvider, PgConfirmResult approval) {
        return paymentConfirmationService.reconcileApproved(pgOrderId, pgProvider, approval);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void failInNewTx(String pgOrderId, PgConfirmResult result) {
        paymentConfirmationService.failPgConfirmation(pgOrderId, result);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void failUnconfirmedInNewTx(String pgOrderId, PgConfirmResult result, PgConfirmAttempt attempt) {
        paymentConfirmationService.failPgConfirmation(pgOrderId, result);
        paymentConfirmationService.releasePgAttempt(pgOrderId, attempt);
    }
}
