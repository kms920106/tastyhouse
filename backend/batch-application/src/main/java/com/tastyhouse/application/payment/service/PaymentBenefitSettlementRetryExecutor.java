package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.payment.event.PaymentBenefitSettlementRetryRequestedEvent;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;

@Component
class PaymentBenefitSettlementRetryExecutor {

    private final PaymentBenefitSettlementLoadPort paymentBenefitSettlementLoadPort;
    private final PaymentBenefitSettlementSavePort paymentBenefitSettlementSavePort;
    private final DomainEventPublisher domainEventPublisher;

    public PaymentBenefitSettlementRetryExecutor(
        PaymentBenefitSettlementLoadPort paymentBenefitSettlementLoadPort,
        PaymentBenefitSettlementSavePort paymentBenefitSettlementSavePort,
        DomainEventPublisher domainEventPublisher
    ) {
        this.paymentBenefitSettlementLoadPort = paymentBenefitSettlementLoadPort;
        this.paymentBenefitSettlementSavePort = paymentBenefitSettlementSavePort;
        this.domainEventPublisher = domainEventPublisher;
    }

    @Transactional
    public Optional<Integer> requestRetryInNewTx(
        Long settlementId,
        PaymentId paymentId,
        PaymentBenefitSettlementType type,
        LocalDateTime dueAt,
        LocalDateTime claimedAt
    ) {
        int attemptsSoFar = paymentBenefitSettlementLoadPort.findRetryAttemptCount(settlementId);
        LocalDateTime nextAttemptAt = PaymentReconcileBackoffPolicy.nextAttemptAt(attemptsSoFar, dueAt, claimedAt);
        if (!paymentBenefitSettlementSavePort.saveRetryScheduleIfDue(settlementId, attemptsSoFar, dueAt, nextAttemptAt)) {
            return Optional.empty();
        }
        domainEventPublisher.publish(new PaymentBenefitSettlementRetryRequestedEvent(paymentId, type));
        return Optional.of(attemptsSoFar + 1);
    }
}
