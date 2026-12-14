package com.tastyhouse.application.order.port.in;

public interface CancelAbandonedOrderUseCase {

    boolean cancelAbandonedOrder(Long orderId);
}
