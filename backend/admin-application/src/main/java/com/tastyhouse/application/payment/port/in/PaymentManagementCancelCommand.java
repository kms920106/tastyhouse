package com.tastyhouse.application.payment.port.in;

import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

public record PaymentManagementCancelCommand(Long orderId) {

    public PaymentManagementCancelCommand {
        if (orderId == null) {
            throw new ApplicationException(ApplicationErrorCode.INVALID_INPUT);
        }
    }

    public static PaymentManagementCancelCommand of(Long orderId) {
        return new PaymentManagementCancelCommand(orderId);
    }
}
