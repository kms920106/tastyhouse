package com.tastyhouse.application.member.referral.service;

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

import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.model.MemberReferralStatus;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.referral.port.out.write.MemberReferralLoadPort;
import com.tastyhouse.testsupport.shared.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReferralRewardRetrySchedulerServiceTest {

    private static final ReferralId FIRST = new ReferralId(1L);
    private static final ReferralId SECOND = new ReferralId(2L);

    private MemberReferralLoadPort loadPort;
    private ReferralRewardRetryExecutor executor;
    private ReferralRewardRetrySchedulerService service;
    private LogCapture logCapture;

    @BeforeEach
    void setUp() {
        loadPort = mock(MemberReferralLoadPort.class);
        executor = mock(ReferralRewardRetryExecutor.class);
        service = new ReferralRewardRetrySchedulerService(loadPort, executor);
        logCapture = LogCapture.attachTo(ReferralRewardRetrySchedulerService.class);
    }

    @AfterEach
    void detachLogCapture() {
        logCapture.detach();
    }

    @Test
    @DisplayName("대상은 생성 5분이 지난 PENDING 추천 관계를 최대 100건 조회한다")
    void queriesPendingReferralsOlderThanFiveMinutes() {
        when(loadPort.findAllPendingIdsCreatedBefore(any(LocalDateTime.class), anyInt())).thenReturn(List.of());

        service.retryReferralRewards();

        ArgumentCaptor<LocalDateTime> createdBefore = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(loadPort).findAllPendingIdsCreatedBefore(createdBefore.capture(), eq(100));
        assertThat(createdBefore.getValue()).isCloseTo(LocalDateTime.now().minusMinutes(5), within(5, ChronoUnit.SECONDS));
    }

    @Test
    @DisplayName("대상이 없으면 실행기를 호출하지 않는다")
    void doesNothingWhenNoTargets() {
        when(loadPort.findAllPendingIdsCreatedBefore(any(LocalDateTime.class), anyInt())).thenReturn(List.of());

        service.retryReferralRewards();

        verifyNoInteractions(executor);
    }

    @Test
    @DisplayName("한 건의 재처리가 실패해도 다음 건을 계속 재처리한다")
    void continuesAfterSingleFailure() {
        when(loadPort.findAllPendingIdsCreatedBefore(any(LocalDateTime.class), anyInt())).thenReturn(List.of(FIRST, SECOND));
        when(executor.requestRetryInNewTx(FIRST)).thenThrow(new IllegalStateException("재처리 실패 시뮬레이션"));
        when(executor.requestRetryInNewTx(SECOND)).thenReturn(true);
        when(loadPort.findById(SECOND)).thenReturn(Optional.of(referral(SECOND, MemberReferralStatus.REWARDED)));

        service.retryReferralRewards();

        verify(executor).requestRetryInNewTx(FIRST);
        verify(executor).requestRetryInNewTx(SECOND);
    }

    @Test
    @DisplayName("재발행 뒤에도 보상 대기로 남으면 리스너 실패로 보고 실패 건수에 센다")
    void countsStillPendingAfterRepublishAsFailure() {
        when(loadPort.findAllPendingIdsCreatedBefore(any(LocalDateTime.class), anyInt())).thenReturn(List.of(FIRST, SECOND));
        when(executor.requestRetryInNewTx(FIRST)).thenReturn(true);
        when(executor.requestRetryInNewTx(SECOND)).thenReturn(true);
        when(loadPort.findById(FIRST)).thenReturn(Optional.of(referral(FIRST, MemberReferralStatus.PENDING)));
        when(loadPort.findById(SECOND)).thenReturn(Optional.of(referral(SECOND, MemberReferralStatus.REWARDED)));

        service.retryReferralRewards();

        assertThat(logCapture.events().stream()
            .filter(event -> event.getLevel() == Level.INFO)
            .map(ILoggingEvent::getFormattedMessage))
            .as("AFTER_COMMIT 리스너의 예외는 Spring이 삼키므로 상태를 다시 읽지 않으면 지급 실패가 실패 0 건으로 보인다")
            .anyMatch(message -> message.contains("지급 1 건") && message.contains("실패 1 건"));
    }

    private static MemberReferral referral(ReferralId id, MemberReferralStatus status) {
        return MemberReferral.reconstitute(id.value(), MemberId.of(10L), MemberId.of(20L), status, null);
    }
}
