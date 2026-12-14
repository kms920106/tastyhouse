package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementSavePort;

@Service
public class PaymentBenefitSettlementService {

    private final PaymentBenefitSettlementLoadPort paymentBenefitSettlementLoadPort;
    private final PaymentBenefitSettlementSavePort paymentBenefitSettlementSavePort;

    public PaymentBenefitSettlementService(
        PaymentBenefitSettlementLoadPort paymentBenefitSettlementLoadPort,
        PaymentBenefitSettlementSavePort paymentBenefitSettlementSavePort
    ) {
        this.paymentBenefitSettlementLoadPort = paymentBenefitSettlementLoadPort;
        this.paymentBenefitSettlementSavePort = paymentBenefitSettlementSavePort;
    }

    public PaymentBenefitSettlement register(PaymentBenefitSettlement settlement) {
        return paymentBenefitSettlementSavePort.save(settlement);
    }

    public Optional<PaymentBenefitSettlement> lockPending(PaymentId paymentId, PaymentBenefitSettlementType type) {
        return paymentBenefitSettlementLoadPort.findByPaymentIdAndTypeForUpdate(paymentId, type)
            .filter(PaymentBenefitSettlement::isPending);
    }

    public Optional<PaymentBenefitSettlement> lock(PaymentId paymentId, PaymentBenefitSettlementType type) {
        return paymentBenefitSettlementLoadPort.findByPaymentIdAndTypeForUpdate(paymentId, type);
    }

    public void complete(PaymentBenefitSettlement settlement, LocalDateTime now) {
        settlement.complete(now);
        paymentBenefitSettlementSavePort.save(settlement);
    }

    public void voidEarn(PaymentBenefitSettlement settlement, LocalDateTime now) {
        settlement.voidEarn(now);
        paymentBenefitSettlementSavePort.save(settlement);
    }
}
