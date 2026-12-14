package com.tastyhouse.application.payment.service;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.in.PaymentCancelCommand;
import com.tastyhouse.application.payment.port.in.PaymentCancelUseCase;
import com.tastyhouse.application.payment.port.out.PaymentCancelResult;

@Service
class PaymentCancelService implements PaymentCancelUseCase {

    private final PaymentCancellationProcessor paymentCancellationProcessor;

    public PaymentCancelService(PaymentCancellationProcessor paymentCancellationProcessor) {
        this.paymentCancellationProcessor = paymentCancellationProcessor;
    }

    @Override
    public PaymentCancelResult cancelPayment(PaymentCancelCommand command) {
        PaymentCancelCode cancelCode = paymentCancellationProcessor.cancel(
            PaymentCancellationActor.member(MemberId.of(command.memberId())),
            PaymentId.of(command.paymentId()),
            command.cancelReason()
        );
        return new PaymentCancelResult(cancelCode.name(), cancelCode.getMessage());
    }
}
