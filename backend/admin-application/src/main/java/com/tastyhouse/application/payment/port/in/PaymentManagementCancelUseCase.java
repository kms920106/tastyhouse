package com.tastyhouse.application.payment.port.in;

public interface PaymentManagementCancelUseCase {

    void cancelByOrder(PaymentManagementCancelCommand command);
}
