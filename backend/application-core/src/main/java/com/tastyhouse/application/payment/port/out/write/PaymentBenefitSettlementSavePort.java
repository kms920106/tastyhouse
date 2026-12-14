package com.tastyhouse.application.payment.port.out.write;

import java.time.LocalDateTime;

import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;

public interface PaymentBenefitSettlementSavePort {

    PaymentBenefitSettlement save(PaymentBenefitSettlement settlement);

    boolean saveRetryScheduleIfDue(
        Long settlementId, int expectedAttemptCount, LocalDateTime dueAt, LocalDateTime nextAttemptAt
    );
}
