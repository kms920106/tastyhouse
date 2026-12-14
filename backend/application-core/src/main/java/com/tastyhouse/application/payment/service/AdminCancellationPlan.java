package com.tastyhouse.application.payment.service;

import com.tastyhouse.domain.payment.vo.PaymentId;

record AdminCancellationPlan(PaymentId paymentId) {

    boolean isUnpaid() {
        return paymentId == null;
    }
}
