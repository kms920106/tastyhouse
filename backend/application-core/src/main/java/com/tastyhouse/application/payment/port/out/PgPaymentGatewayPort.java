package com.tastyhouse.application.payment.port.out;

public interface PgPaymentGatewayPort {

    boolean supports(String pgProvider);

    PgConfirmResult confirmPayment(
        String pgProvider, Long paymentId, String paymentKey, String pgOrderId, int amount, String idempotencyKey
    );

    PgCancelResult cancelPayment(String pgProvider, String pgTid, String cancelReason, int refundableAmount);

    PgPaymentLookupResult lookupPayment(String pgProvider, String pgOrderId);

    PgCancelLookupResult lookupCancellation(String pgProvider, String pgOrderId, String paymentKey);
}
