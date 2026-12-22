package com.tastyhouse.application.payment.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PgProvider;
import com.tastyhouse.application.member.service.MemberActiveLockService;
import com.tastyhouse.application.payment.port.out.PgConfirmResult;

@Component
class PaymentConfirmationExecutor {

    private final PaymentConfirmationService paymentConfirmationService;
    private final MemberActiveLockService memberActiveLockService;

    public PaymentConfirmationExecutor(
        PaymentConfirmationService paymentConfirmationService,
        MemberActiveLockService memberActiveLockService
    ) {
        this.paymentConfirmationService = paymentConfirmationService;
        this.memberActiveLockService = memberActiveLockService;
    }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public PgConfirmationTarget prepareInNewTx(MemberId memberId, String pgOrderId, int amount) {
        return paymentConfirmationService.preparePgConfirmation(memberId, pgOrderId, amount);
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public PgConfirmAttempt recordPgAttemptInNewTx(MemberId memberId, String pgOrderId, PgProvider pgProvider) {
        PgConfirmAttempt attempt = paymentConfirmationService.recordPgAttempt(pgOrderId, pgProvider);
        memberActiveLockService.lockActive(memberId);
        return attempt;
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
