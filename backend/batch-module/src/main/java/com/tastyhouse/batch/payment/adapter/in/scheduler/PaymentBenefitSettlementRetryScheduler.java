package com.tastyhouse.batch.payment.adapter.in.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tastyhouse.application.payment.port.in.RetryPaymentBenefitSettlementsUseCase;

@Component
class PaymentBenefitSettlementRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentBenefitSettlementRetryScheduler.class);

    private final RetryPaymentBenefitSettlementsUseCase retryPaymentBenefitSettlementsUseCase;

    public PaymentBenefitSettlementRetryScheduler(
        RetryPaymentBenefitSettlementsUseCase retryPaymentBenefitSettlementsUseCase
    ) {
        this.retryPaymentBenefitSettlementsUseCase = retryPaymentBenefitSettlementsUseCase;
    }

    @Scheduled(cron = "${payment.settlement-retry.cron:0 5/10 * * * *}")
    public void retryPaymentBenefitSettlements() {
        log.debug("=== 결제 혜택 정산 재처리 스케줄러 시작 ===");

        try {
            retryPaymentBenefitSettlementsUseCase.retryPaymentBenefitSettlements();
            log.debug("=== 결제 혜택 정산 재처리 스케줄러 완료 ===");
        } catch (Exception e) {
            log.error("결제 혜택 정산 재처리 중 오류 발생", e);
        }
    }
}
