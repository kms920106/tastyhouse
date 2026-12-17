package com.tastyhouse.application.payment.port.out;

public enum PgConfirmFailure {

    ALREADY_PROCESSED,
    CONCURRENT_REQUEST,
    REJECTED,
    NO_RESPONSE,
    UNKNOWN
}
