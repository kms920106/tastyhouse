package com.tastyhouse.webapi.integration.support;

import com.tastyhouse.application.payment.port.out.PgConfirmFailure;
import com.tastyhouse.application.payment.port.out.PgPaymentLookupResult;
import com.tastyhouse.application.payment.port.out.PgPaymentLookupStatus;

public final class PgLookupResults {

    private PgLookupResults() {
    }

    public static PgPaymentLookupResult approved(String paymentKey, String pgOrderId, int approvedAmount, int orderAmount) {
        return new PgPaymentLookupResult(
            PgPaymentLookupStatus.APPROVED,
            PgConfirmResults.approved(paymentKey, pgOrderId, approvedAmount, orderAmount)
        );
    }

    public static PgPaymentLookupResult notApproved(String paymentKey) {
        return new PgPaymentLookupResult(
            PgPaymentLookupStatus.NOT_APPROVED,
            PgConfirmResults.failed(paymentKey, PgConfirmFailure.REJECTED, "REJECT_CARD_PAYMENT")
        );
    }

    public static PgPaymentLookupResult unknown(String paymentKey) {
        return new PgPaymentLookupResult(
            PgPaymentLookupStatus.UNKNOWN,
            PgConfirmResults.failed(paymentKey, PgConfirmFailure.UNKNOWN, "UNKNOWN_PAYMENT_ERROR")
        );
    }
}
