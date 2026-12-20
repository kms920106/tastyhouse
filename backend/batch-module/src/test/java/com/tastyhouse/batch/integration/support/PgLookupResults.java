package com.tastyhouse.batch.integration.support;

import java.time.LocalDateTime;

import com.tastyhouse.application.payment.port.out.PgConfirmFailure;
import com.tastyhouse.application.payment.port.out.PgConfirmResult;
import com.tastyhouse.application.payment.port.out.PgPaymentLookupResult;
import com.tastyhouse.application.payment.port.out.PgPaymentLookupStatus;
import com.tastyhouse.application.payment.port.out.TossPaymentDetail;

public final class PgLookupResults {

    private PgLookupResults() {
    }

    public static PgPaymentLookupResult approved(String paymentKey, String pgOrderId, int approvedAmount, int orderAmount) {
        return new PgPaymentLookupResult(
            PgPaymentLookupStatus.APPROVED,
            approvedConfirm(paymentKey, pgOrderId, approvedAmount, orderAmount)
        );
    }

    public static PgPaymentLookupResult notApproved(String paymentKey) {
        return new PgPaymentLookupResult(
            PgPaymentLookupStatus.NOT_APPROVED,
            failedConfirm(paymentKey, PgConfirmFailure.REJECTED, "REJECT_CARD_PAYMENT")
        );
    }

    public static PgPaymentLookupResult unknown(String paymentKey) {
        return new PgPaymentLookupResult(
            PgPaymentLookupStatus.UNKNOWN,
            failedConfirm(paymentKey, PgConfirmFailure.UNKNOWN, "UNKNOWN_PAYMENT_ERROR")
        );
    }

    private static PgConfirmResult approvedConfirm(String paymentKey, String pgOrderId, int approvedAmount, int orderAmount) {
        LocalDateTime approvedAt = LocalDateTime.now();
        return new PgConfirmResult(
            true,
            paymentKey,
            "DONE",
            approvedAmount,
            approvedAt,
            "https://receipt.example.com/integration",
            "신한",
            "1234-****-****-5678",
            0,
            null,
            null,
            null,
            approvedDetail(paymentKey, pgOrderId, orderAmount, approvedAt)
        );
    }

    private static PgConfirmResult failedConfirm(String paymentKey, PgConfirmFailure failure, String errorCode) {
        return new PgConfirmResult(
            false,
            paymentKey,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            errorCode,
            "PG 승인에 실패했습니다.",
            failure,
            null
        );
    }

    private static TossPaymentDetail approvedDetail(String paymentKey, String pgOrderId, int orderAmount, LocalDateTime approvedAt) {
        return new TossPaymentDetail(
            "2022-11-16",
            paymentKey,
            "NORMAL",
            pgOrderId,
            "통합 테스트 주문",
            "tvivarepublica",
            "KRW",
            "카드",
            orderAmount,
            orderAmount,
            "DONE",
            approvedAt,
            approvedAt,
            false,
            "integration-transaction-key",
            9_091,
            909,
            false,
            0,
            0,
            true,
            orderAmount,
            "4V",
            "41",
            "12345678****567*",
            0,
            "00000000",
            false,
            "신용",
            "개인",
            "READY",
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "https://receipt.example.com/integration",
            "https://checkout.example.com/integration",
            null,
            null,
            "KR"
        );
    }
}
