package com.tastyhouse.webapi.integration.support;

import com.tastyhouse.application.payment.port.out.PgCancelLookupResult;
import com.tastyhouse.application.payment.port.out.PgCancelLookupStatus;

public final class PgCancelLookupResults {

    private PgCancelLookupResults() {
    }

    public static PgCancelLookupResult canceled() {
        return new PgCancelLookupResult(PgCancelLookupStatus.CANCELED, "CANCELED");
    }

    public static PgCancelLookupResult notCanceled() {
        return new PgCancelLookupResult(PgCancelLookupStatus.NOT_CANCELED, "DONE");
    }

    public static PgCancelLookupResult partialCanceled() {
        return new PgCancelLookupResult(PgCancelLookupStatus.UNKNOWN, "PARTIAL_CANCELED");
    }

    public static PgCancelLookupResult paymentMismatch() {
        return new PgCancelLookupResult(PgCancelLookupStatus.UNKNOWN, "PAYMENT_MISMATCH");
    }

    public static PgCancelLookupResult lookupNotFound() {
        return new PgCancelLookupResult(PgCancelLookupStatus.NOT_CANCELED, "NOT_FOUND_PAYMENT");
    }

    public static PgCancelLookupResult lookupUnknown(String errorCode) {
        return new PgCancelLookupResult(PgCancelLookupStatus.UNKNOWN, errorCode);
    }
}
