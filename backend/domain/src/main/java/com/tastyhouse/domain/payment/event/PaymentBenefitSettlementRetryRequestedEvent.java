package com.tastyhouse.domain.payment.event;

import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;

public record PaymentBenefitSettlementRetryRequestedEvent(
    PaymentId paymentId,
    PaymentBenefitSettlementType type
) {
}
