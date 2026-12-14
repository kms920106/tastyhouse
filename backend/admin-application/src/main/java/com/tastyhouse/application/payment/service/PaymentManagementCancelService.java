package com.tastyhouse.application.payment.service;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.application.payment.port.in.PaymentManagementCancelCommand;
import com.tastyhouse.application.payment.port.in.PaymentManagementCancelUseCase;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

@Service
class PaymentManagementCancelService implements PaymentManagementCancelUseCase {

    static final String ADMIN_CANCEL_REASON = "관리자 주문 취소";

    private final PaymentCancellationProcessor paymentCancellationProcessor;

    public PaymentManagementCancelService(PaymentCancellationProcessor paymentCancellationProcessor) {
        this.paymentCancellationProcessor = paymentCancellationProcessor;
    }

    @Override
    public void cancelByOrder(PaymentManagementCancelCommand command) {
        OrderId orderId = OrderId.of(command.orderId());
        PaymentCancelCode cancelCode = paymentCancellationProcessor.cancelByAdmin(orderId, ADMIN_CANCEL_REASON);
        if (cancelCode == PaymentCancelCode.SUCCESS) {
            return;
        }
        if (cancelCode == PaymentCancelCode.CANCEL_FAILED) {
            throw new ApplicationException(AdminErrorCode.ORDER_PAYMENT_CANCEL_FAILED);
        }
        throw new ApplicationException(AdminErrorCode.ORDER_CANCEL_CONFLICT, cancelCode.getMessage());
    }
}
