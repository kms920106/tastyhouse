package com.tastyhouse.infrastructure.tosspayments;

record TossPaymentCancelRequest(
    String cancelReason,
    Integer refundableAmount
) {
}
