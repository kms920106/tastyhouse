package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.application.payment.port.in.RetryPaymentBenefitSettlementsUseCase;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;

@Service
class PaymentBenefitSettlementRetrySchedulerService implements RetryPaymentBenefitSettlementsUseCase {

    private static final Logger log = LoggerFactory.getLogger(PaymentBenefitSettlementRetrySchedulerService.class);

    private static final int SETTLE_MINUTES = 5;

    private static final int BATCH_LIMIT = 100;

    private static final int MANUAL_REQUIRED_ATTEMPTS = 10;

    private static final int MAX_CONSECUTIVE_CLAIM_FAILURES = 3;

    private final PaymentBenefitSettlementLoadPort paymentBenefitSettlementLoadPort;
    private final PaymentBenefitSettlementRetryExecutor paymentBenefitSettlementRetryExecutor;

    public PaymentBenefitSettlementRetrySchedulerService(
        PaymentBenefitSettlementLoadPort paymentBenefitSettlementLoadPort,
        PaymentBenefitSettlementRetryExecutor paymentBenefitSettlementRetryExecutor
    ) {
        this.paymentBenefitSettlementLoadPort = paymentBenefitSettlementLoadPort;
        this.paymentBenefitSettlementRetryExecutor = paymentBenefitSettlementRetryExecutor;
    }

    @Override
    public void retryPaymentBenefitSettlements() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime createdBefore = now.minusMinutes(SETTLE_MINUTES);

        List<PaymentBenefitSettlement> settlements = paymentBenefitSettlementLoadPort.findAllRetryDue(
            PaymentBenefitSettlementStatus.PENDING, createdBefore, now, BATCH_LIMIT
        );
        if (settlements.isEmpty()) {
            log.debug("결제 혜택 정산 재처리 대상 없음: createdBefore={}", createdBefore);
            return;
        }

        int settled = 0;
        int failed = 0;
        int claimErrors = 0;
        int claimedElsewhere = 0;
        int manualRequired = 0;
        int consecutiveClaimFailures = 0;

        for (int index = 0; index < settlements.size(); index++) {
            PaymentBenefitSettlement settlement = settlements.get(index);

            Optional<Integer> claimed;
            try {
                claimed = paymentBenefitSettlementRetryExecutor.requestRetryInNewTx(
                    settlement.getId(), settlement.getPaymentId(), settlement.getSettlementType(), now, LocalDateTime.now()
                );
                consecutiveClaimFailures = 0;
            } catch (Exception e) {
                claimErrors++;
                consecutiveClaimFailures++;
                log.error("결제 혜택 정산 재처리 차례 선점 실패: paymentId={}, type={}, settlementId={}",
                    settlement.getPaymentId().value(), settlement.getSettlementType(), settlement.getId(), e);
                if (consecutiveClaimFailures >= MAX_CONSECUTIVE_CLAIM_FAILURES) {
                    log.error("결제 혜택 정산 재처리 차례 선점이 {} 건 연속 실패해 이번 주기를 중단: 남은 대상 {} 건",
                        consecutiveClaimFailures, settlements.size() - index - 1);
                    break;
                }
                continue;
            }
            if (claimed.isEmpty()) {
                claimedElsewhere++;
                log.debug("결제 혜택 정산 재처리 차례를 다른 실행이 가져감: paymentId={}, type={}, settlementId={}",
                    settlement.getPaymentId().value(), settlement.getSettlementType(), settlement.getId());
                continue;
            }
            int attemptCount = claimed.get();

            Optional<PaymentBenefitSettlementStatus> status = paymentBenefitSettlementLoadPort.findStatus(
                settlement.getPaymentId(), settlement.getSettlementType()
            );
            if (status.isPresent() && status.get() != PaymentBenefitSettlementStatus.PENDING) {
                settled++;
                continue;
            }

            failed++;
            log.error(
                "{} 결제 혜택 정산 재처리 후에도 정산되지 않음 — paymentId={}, type={}, settlementId={}, attempt={}",
                PaymentLogMarkers.PAYMENT_SETTLEMENT_RETRY_FAILED, settlement.getPaymentId().value(),
                settlement.getSettlementType(), settlement.getId(), attemptCount
            );
            if (attemptCount >= MANUAL_REQUIRED_ATTEMPTS) {
                manualRequired++;
                log.error(
                    "{} 결제 혜택 정산이 {} 회 재처리에도 정산되지 않음(수동 확인 필요, 재처리는 계속) — paymentId={}, type={}, settlementId={}, attempt={}",
                    PaymentLogMarkers.PAYMENT_SETTLEMENT_MANUAL_REQUIRED, attemptCount, settlement.getPaymentId().value(),
                    settlement.getSettlementType(), settlement.getId(), attemptCount
                );
            }
        }

        log.info("결제 혜택 정산 재처리 완료: createdBefore={}, 대상 {} 건, 정산 {} 건, 미정산 {} 건, 차례 선점 실패 {} 건, 다른 실행이 처리 {} 건, 수동 확인 필요 {} 건",
            createdBefore, settlements.size(), settled, failed, claimErrors, claimedElsewhere, manualRequired);
    }
}
