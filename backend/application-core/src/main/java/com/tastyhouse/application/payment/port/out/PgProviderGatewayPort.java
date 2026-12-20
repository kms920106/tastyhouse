package com.tastyhouse.application.payment.port.out;

public interface PgProviderGatewayPort {

    PgProviderCode provider();

    PgConfirmResult confirmPayment(Long paymentId, String paymentKey, String pgOrderId, int amount, String idempotencyKey);

    PgCancelResult cancelPayment(String pgTid, String cancelReason, int refundableAmount);

    PgPaymentLookupResult lookupPayment(String pgOrderId);

    PgCancelLookupResult lookupCancellation(String pgOrderId, String paymentKey);
}
