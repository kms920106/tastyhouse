package com.tastyhouse.application.order.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.application.order.port.in.OrderManagementStatusTransitionUseCase;
import com.tastyhouse.application.order.port.in.OrderStatusChangeCommand;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

@Service
@Transactional
class OrderManagementStatusTransitionService implements OrderManagementStatusTransitionUseCase {

    private final OrderTransitionService orderTransitionService;
    private final PaymentLoadPort paymentLoadPort;

    public OrderManagementStatusTransitionService(
        OrderTransitionService orderTransitionService,
        PaymentLoadPort paymentLoadPort
    ) {
        this.orderTransitionService = orderTransitionService;
        this.paymentLoadPort = paymentLoadPort;
    }

    @Override
    public void changeStatus(OrderStatusChangeCommand command) {
        OrderId orderId = OrderId.of(command.orderId());
        OrderStatus orderStatus = OrderStatus.from(command.status());
        if (orderStatus == OrderStatus.CONFIRMED) {
            confirm(orderId);
            return;
        }
        orderTransitionService.changeStatus(orderId, orderStatus);
    }

    private void confirm(OrderId orderId) {
        Optional<Payment> payment = paymentLoadPort.findByOrderIdForUpdate(orderId);
        Order order = orderTransitionService.loadForUpdate(orderId);
        if (!isPaymentCompleted(payment)) {
            throw new ApplicationException(AdminErrorCode.ORDER_CONFIRM_PAYMENT_NOT_COMPLETED);
        }
        orderTransitionService.changeStatus(order, OrderStatus.CONFIRMED);
    }

    private boolean isPaymentCompleted(Optional<Payment> payment) {
        return payment
            .map(Payment::getPaymentStatus)
            .filter(status -> status == PaymentStatus.COMPLETED)
            .isPresent();
    }
}
