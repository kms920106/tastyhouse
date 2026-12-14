package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;
import com.tastyhouse.testsupport.shared.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PaymentBenefitSettlementRetrySchedulerServiceTest {

    private PaymentBenefitSettlementLoadPort loadPort;
    private PaymentBenefitSettlementRetryExecutor executor;
    private PaymentBenefitSettlementRetrySchedulerService service;
    private LogCapture logCapture;

    @BeforeEach
    void setUp() {
        loadPort = mock(PaymentBenefitSettlementLoadPort.class);
        executor = mock(PaymentBenefitSettlementRetryExecutor.class);
        service = new PaymentBenefitSettlementRetrySchedulerService(loadPort, executor);
        logCapture = LogCapture.attachTo(PaymentBenefitSettlementRetrySchedulerService.class);
    }

    @AfterEach
    void detachLogCapture() {
        logCapture.detach();
    }

    @Test
    @DisplayName("대상은 생성 5분이 지나고 재처리 차례가 된 PENDING 정산 행을 최대 100건 조회한다")
    void queriesPendingSettlementsOlderThanFiveMinutes() {
        givenTargets(List.of());

        LocalDateTime before = LocalDateTime.now();
        service.retryPaymentBenefitSettlements();

        ArgumentCaptor<LocalDateTime> createdBefore = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> dueAt = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(loadPort).findAllRetryDue(
            eq(PaymentBenefitSettlementStatus.PENDING), createdBefore.capture(), dueAt.capture(), eq(100)
        );
        assertThat(createdBefore.getValue()).isEqualTo(dueAt.getValue().minusMinutes(5));
        assertThat(dueAt.getValue()).isCloseTo(before, within(5, ChronoUnit.SECONDS));
        verifyNoInteractions(executor);
        assertThat(logCapture.events()).isEmpty();
    }

    @Test
    @DisplayName("재처리 뒤 정산 행이 COMPLETED·VOIDED면 성공으로 보고 오류 로그를 남기지 않는다")
    void settledAfterRetry_isSuccess() {
        givenTargets(List.of(pending(1L, PaymentBenefitSettlementType.CANCELLATION), pending(2L, PaymentBenefitSettlementType.ON_SITE_EARN)));
        givenClaimed(1L, 1);
        givenClaimed(2L, 1);
        givenStatus(1L, PaymentBenefitSettlementType.CANCELLATION, PaymentBenefitSettlementStatus.COMPLETED);
        givenStatus(2L, PaymentBenefitSettlementType.ON_SITE_EARN, PaymentBenefitSettlementStatus.VOIDED);

        service.retryPaymentBenefitSettlements();

        assertThat(eventsAt(Level.ERROR)).isEmpty();
        assertThat(eventsAt(Level.INFO).getFirst().getFormattedMessage()).contains("대상 2 건", "정산 2 건", "미정산 0 건");
    }

    @Test
    @DisplayName("선점이 빈 값이면 다른 실행이 가져간 것으로 보고 상태 확인 없이 건너뛴다")
    void claimedElsewhere_skips() {
        givenTargets(List.of(pending(1L, PaymentBenefitSettlementType.CANCELLATION)));
        when(executor.requestRetryInNewTx(eq(1L), any(), any(), any(), any())).thenReturn(Optional.empty());

        service.retryPaymentBenefitSettlements();

        verify(loadPort, never()).findStatus(any(), any());
        assertThat(eventsAt(Level.ERROR)).isEmpty();
        assertThat(eventsAt(Level.INFO).getFirst().getFormattedMessage()).contains("다른 실행이 처리 1 건");
    }

    @Test
    @DisplayName("선점이 예외로 끝나면 로그를 남기고 다음 건을 계속 처리한다")
    void claimFailure_continuesWithNext() {
        givenTargets(List.of(pending(1L, PaymentBenefitSettlementType.CANCELLATION), pending(2L, PaymentBenefitSettlementType.CANCELLATION)));
        when(executor.requestRetryInNewTx(eq(1L), any(), any(), any(), any())).thenThrow(new IllegalStateException("db down"));
        givenClaimed(2L, 1);
        givenStatus(2L, PaymentBenefitSettlementType.CANCELLATION, PaymentBenefitSettlementStatus.COMPLETED);

        service.retryPaymentBenefitSettlements();

        verify(executor).requestRetryInNewTx(eq(2L), any(), any(), any(), any());
        List<ILoggingEvent> errors = eventsAt(Level.ERROR);
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst().getFormattedMessage()).contains("차례 선점 실패", "settlementId=1");
        assertThat(eventsAt(Level.INFO).getFirst().getFormattedMessage()).contains("정산 1 건", "차례 선점 실패 1 건");
    }

    @Test
    @DisplayName("선점이 3건 연속 예외로 끝나면 이번 주기를 중단하고 남은 대상을 처리하지 않는다")
    void consecutiveClaimFailures_stopCycle() {
        givenTargets(List.of(
            pending(1L, PaymentBenefitSettlementType.CANCELLATION),
            pending(2L, PaymentBenefitSettlementType.CANCELLATION),
            pending(3L, PaymentBenefitSettlementType.CANCELLATION),
            pending(4L, PaymentBenefitSettlementType.CANCELLATION)
        ));
        when(executor.requestRetryInNewTx(anyLong(), any(), any(), any(), any())).thenThrow(new IllegalStateException("db down"));

        service.retryPaymentBenefitSettlements();

        verify(executor, times(3)).requestRetryInNewTx(anyLong(), any(), any(), any(), any());
        verify(executor, never()).requestRetryInNewTx(eq(4L), any(), any(), any(), any());
        assertThat(eventsAt(Level.ERROR).getLast().getFormattedMessage()).contains("3 건 연속 실패", "남은 대상 1 건");
    }

    @Test
    @DisplayName("재처리 뒤에도 PENDING이면 PAYMENT_SETTLEMENT_RETRY_FAILED ERROR를 남긴다")
    void stillPendingAfterRetry_logsRetryFailed() {
        givenTargets(List.of(pending(1L, PaymentBenefitSettlementType.CANCELLATION)));
        givenClaimed(1L, 3);
        givenStatus(1L, PaymentBenefitSettlementType.CANCELLATION, PaymentBenefitSettlementStatus.PENDING);

        service.retryPaymentBenefitSettlements();

        List<ILoggingEvent> errors = eventsAt(Level.ERROR);
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst().getFormattedMessage())
            .contains(PaymentLogMarkers.PAYMENT_SETTLEMENT_RETRY_FAILED, "paymentId=101", "type=CANCELLATION", "attempt=3");
    }

    @Test
    @DisplayName("시도 횟수가 10 이상인데도 PENDING이면 PAYMENT_SETTLEMENT_MANUAL_REQUIRED ERROR를 추가로 남긴다(대상에서 빼지 않음)")
    void tenAttemptsStillPending_logsManualRequired() {
        givenTargets(List.of(pending(1L, PaymentBenefitSettlementType.ON_SITE_EARN)));
        givenClaimed(1L, 10);
        givenStatus(1L, PaymentBenefitSettlementType.ON_SITE_EARN, PaymentBenefitSettlementStatus.PENDING);

        service.retryPaymentBenefitSettlements();

        List<ILoggingEvent> errors = eventsAt(Level.ERROR);
        assertThat(errors).hasSize(2);
        assertThat(errors.get(0).getFormattedMessage()).contains(PaymentLogMarkers.PAYMENT_SETTLEMENT_RETRY_FAILED);
        assertThat(errors.get(1).getFormattedMessage())
            .contains(PaymentLogMarkers.PAYMENT_SETTLEMENT_MANUAL_REQUIRED, "paymentId=101", "attempt=10");
    }

    @Test
    @DisplayName("시도 횟수가 10 미만이면 PENDING이어도 MANUAL_REQUIRED를 남기지 않는다")
    void belowTenAttempts_doesNotLogManualRequired() {
        givenTargets(List.of(pending(1L, PaymentBenefitSettlementType.ON_SITE_EARN)));
        givenClaimed(1L, 9);
        givenStatus(1L, PaymentBenefitSettlementType.ON_SITE_EARN, PaymentBenefitSettlementStatus.PENDING);

        service.retryPaymentBenefitSettlements();

        assertThat(eventsAt(Level.ERROR))
            .noneMatch(event -> event.getFormattedMessage().contains(PaymentLogMarkers.PAYMENT_SETTLEMENT_MANUAL_REQUIRED));
    }

    private void givenTargets(List<PaymentBenefitSettlement> settlements) {
        when(loadPort.findAllRetryDue(eq(PaymentBenefitSettlementStatus.PENDING), any(LocalDateTime.class), any(LocalDateTime.class), eq(100)))
            .thenReturn(settlements);
    }

    private void givenClaimed(Long settlementId, int attemptCount) {
        when(executor.requestRetryInNewTx(eq(settlementId), any(), any(), any(), any())).thenReturn(Optional.of(attemptCount));
    }

    private void givenStatus(Long settlementId, PaymentBenefitSettlementType type, PaymentBenefitSettlementStatus status) {
        when(loadPort.findStatus(paymentIdOf(settlementId), type)).thenReturn(Optional.of(status));
    }

    private static PaymentBenefitSettlement pending(Long settlementId, PaymentBenefitSettlementType type) {
        return PaymentBenefitSettlement.reconstitute(
            settlementId, paymentIdOf(settlementId), type, PaymentBenefitSettlementStatus.PENDING,
            MemberId.of(7L), null, 0, 100, null, LocalDateTime.now().minusHours(1)
        );
    }

    private static PaymentId paymentIdOf(Long settlementId) {
        return PaymentId.of(100L + settlementId);
    }

    private List<ILoggingEvent> eventsAt(Level level) {
        return logCapture.events().stream().filter(event -> event.getLevel() == level).toList();
    }
}
