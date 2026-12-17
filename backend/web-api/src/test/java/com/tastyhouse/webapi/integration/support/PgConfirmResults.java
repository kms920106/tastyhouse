package com.tastyhouse.webapi.integration.support;

import java.time.LocalDateTime;

import com.tastyhouse.application.payment.port.out.PgConfirmFailure;
import com.tastyhouse.application.payment.port.out.PgConfirmResult;
import com.tastyhouse.application.payment.port.out.TossPaymentDetail;

public final class PgConfirmResults {

    private PgConfirmResults() {
    }

    public static PgConfirmResult approved(String paymentKey, String pgOrderId, int approvedAmount, int orderAmount) {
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

    public static PgConfirmResult rejected(String paymentKey) {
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
            "REJECT_CARD_PAYMENT",
            "카드 승인이 거절되었습니다.",
            PgConfirmFailure.REJECTED,
            null
        );
    }

    public static PgConfirmResult failed(String paymentKey, PgConfirmFailure failure, String errorCode) {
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
