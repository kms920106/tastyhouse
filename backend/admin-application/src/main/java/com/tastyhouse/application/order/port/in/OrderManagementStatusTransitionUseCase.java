package com.tastyhouse.application.order.port.in;

public interface OrderManagementStatusTransitionUseCase {

    void changeStatus(OrderStatusChangeCommand command);
}
