package com.tastyhouse.application.payment.service;

final class PaymentLogMarkers {

    static final String PG_DB_MISMATCH = "PG_DB_MISMATCH";

    static final String PG_CONFIRM_UNKNOWN = "PG_CONFIRM_UNKNOWN";

    static final String PG_RECONCILE_MANUAL_REQUIRED = "PG_RECONCILE_MANUAL_REQUIRED";

    static final String PG_CANCEL_NOT_FOUND = "PG_CANCEL_NOT_FOUND";

    static final String PG_CANCEL_UNKNOWN = "PG_CANCEL_UNKNOWN";

    static final String PAYMENT_SETTLEMENT_RETRY_FAILED = "PAYMENT_SETTLEMENT_RETRY_FAILED";

    static final String PAYMENT_SETTLEMENT_MANUAL_REQUIRED = "PAYMENT_SETTLEMENT_MANUAL_REQUIRED";

    private PaymentLogMarkers() {
    }
}
