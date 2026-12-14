package com.tastyhouse.application.payment.port.out;

public enum PgCancelFailure {

    ALREADY_CANCELED,
    NOT_FOUND,
    REJECTED,
    CONCURRENT_REQUEST,
    UNKNOWN
}
