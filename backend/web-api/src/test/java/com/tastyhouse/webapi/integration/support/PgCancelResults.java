package com.tastyhouse.webapi.integration.support;

import com.tastyhouse.application.payment.port.out.PgCancelFailure;
import com.tastyhouse.application.payment.port.out.PgCancelResult;

public final class PgCancelResults {

    public static final String ALREADY_CANCELED_PAYMENT = "ALREADY_CANCELED_PAYMENT";
    public static final String NOT_FOUND_PAYMENT = "NOT_FOUND_PAYMENT";
    public static final String FORBIDDEN_CONSECUTIVE_REQUEST = "FORBIDDEN_CONSECUTIVE_REQUEST";
    public static final String PG_SERVER_ERROR = "PG_SERVER_ERROR";
    public static final String NOT_CANCELABLE_PAYMENT = "NOT_CANCELABLE_PAYMENT";
    public static final String NOT_MATCHES_REFUNDABLE_AMOUNT = "NOT_MATCHES_REFUNDABLE_AMOUNT";

    private PgCancelResults() {
    }

    public static PgCancelResult succeeded() {
        return new PgCancelResult(true, null, null, null);
    }

    public static PgCancelResult failed(PgCancelFailure failure, String errorCode) {
        return new PgCancelResult(false, errorCode, "PG 취소에 실패했습니다.", failure);
    }
}
