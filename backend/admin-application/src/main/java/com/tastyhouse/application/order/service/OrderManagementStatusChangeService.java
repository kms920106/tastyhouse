package com.tastyhouse.application.order.service;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.application.order.port.in.OrderManagementStatusChangeUseCase;
import com.tastyhouse.application.order.port.in.OrderManagementStatusTransitionUseCase;
import com.tastyhouse.application.order.port.in.OrderStatusChangeCommand;
import com.tastyhouse.application.payment.port.in.PaymentManagementCancelCommand;
import com.tastyhouse.application.payment.port.in.PaymentManagementCancelUseCase;

@Service
class OrderManagementStatusChangeService implements OrderManagementStatusChangeUseCase {

    private final OrderManagementStatusTransitionUseCase orderManagementStatusTransitionUseCase;
    private final PaymentManagementCancelUseCase paymentManagementCancelUseCase;

    public OrderManagementStatusChangeService(
        OrderManagementStatusTransitionUseCase orderManagementStatusTransitionUseCase,
        PaymentManagementCancelUseCase paymentManagementCancelUseCase
    ) {
        this.orderManagementStatusTransitionUseCase = orderManagementStatusTransitionUseCase;
        this.paymentManagementCancelUseCase = paymentManagementCancelUseCase;
    }

    @Override
    public void changeStatus(OrderStatusChangeCommand command) {
        if (OrderStatus.from(command.status()) == OrderStatus.CANCELLED) {
            PaymentManagementCancelCommand cancelCommand = PaymentManagementCancelCommand.of(command.orderId());
            paymentManagementCancelUseCase.cancelByOrder(cancelCommand);
            return;
        }
        orderManagementStatusTransitionUseCase.changeStatus(command);
    }
}
