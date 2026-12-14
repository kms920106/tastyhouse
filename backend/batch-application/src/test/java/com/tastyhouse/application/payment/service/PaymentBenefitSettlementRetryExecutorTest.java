package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.payment.event.PaymentBenefitSettlementRetryRequestedEvent;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentBenefitSettlementRetryExecutorTest {

    private static final Long SETTLEMENT_ID = 11L;
    private static final PaymentId PAYMENT_ID = PaymentId.of(21L);
    private static final LocalDateTime DUE_AT = LocalDateTime.of(2026, 12, 14, 9, 5);
    private static final LocalDateTime CLAIMED_AT = DUE_AT.plusSeconds(3);

    private PaymentBenefitSettlementLoadPort loadPort;
    private PaymentBenefitSettlementSavePort savePort;
    private DomainEventPublisher domainEventPublisher;
    private PaymentBenefitSettlementRetryExecutor executor;

    @BeforeEach
    void setUp() {
        loadPort = mock(PaymentBenefitSettlementLoadPort.class);
        savePort = mock(PaymentBenefitSettlementSavePort.class);
        domainEventPublisher = mock(DomainEventPublisher.class);
        executor = new PaymentBenefitSettlementRetryExecutor(loadPort, savePort, domainEventPublisher);
    }

    @Test
    @DisplayName("선점에 성공하면 백오프 정책의 다음 시각으로 일정을 저장하고 재처리 이벤트를 발행한 뒤 새 시도 횟수를 돌려준다")
    void requestRetryInNewTx_publishesEventWhenClaimed() {
        when(loadPort.findRetryAttemptCount(SETTLEMENT_ID)).thenReturn(2);
        LocalDateTime expectedNextAt = PaymentReconcileBackoffPolicy.nextAttemptAt(2, DUE_AT, CLAIMED_AT);
        when(savePort.saveRetryScheduleIfDue(SETTLEMENT_ID, 2, DUE_AT, expectedNextAt)).thenReturn(true);

        Optional<Integer> attempt = executor.requestRetryInNewTx(
            SETTLEMENT_ID, PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION, DUE_AT, CLAIMED_AT
        );

        assertThat(attempt).contains(3);
        verify(savePort).saveRetryScheduleIfDue(SETTLEMENT_ID, 2, DUE_AT, expectedNextAt);
        verify(domainEventPublisher).publish(
            new PaymentBenefitSettlementRetryRequestedEvent(PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION)
        );
    }

    @Test
    @DisplayName("조건부 저장이 0건이면(다른 실행이 먼저 가져갔거나 이미 정산됨) 이벤트를 발행하지 않고 빈 값을 돌려준다")
    void requestRetryInNewTx_doesNotPublishWhenNotClaimed() {
        when(loadPort.findRetryAttemptCount(SETTLEMENT_ID)).thenReturn(0);
        when(savePort.saveRetryScheduleIfDue(anyLong(), anyInt(), any(LocalDateTime.class), any(LocalDateTime.class)))
            .thenReturn(false);

        Optional<Integer> attempt = executor.requestRetryInNewTx(
            SETTLEMENT_ID, PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN, DUE_AT, CLAIMED_AT
        );

        assertThat(attempt).isEmpty();
        verifyNoInteractions(domainEventPublisher);
    }
}
