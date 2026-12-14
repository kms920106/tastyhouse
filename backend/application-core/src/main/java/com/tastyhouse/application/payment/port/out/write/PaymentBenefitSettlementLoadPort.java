package com.tastyhouse.application.payment.port.out.write;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;

public interface PaymentBenefitSettlementLoadPort {

    Optional<PaymentBenefitSettlement> findByPaymentIdAndTypeForUpdate(PaymentId paymentId, PaymentBenefitSettlementType type);

    Optional<PaymentBenefitSettlementStatus> findStatus(PaymentId paymentId, PaymentBenefitSettlementType type);

    List<PaymentBenefitSettlement> findAllRetryDue(
        PaymentBenefitSettlementStatus status, LocalDateTime createdBefore, LocalDateTime dueAt, int limit
    );

    int findRetryAttemptCount(Long settlementId);
}
