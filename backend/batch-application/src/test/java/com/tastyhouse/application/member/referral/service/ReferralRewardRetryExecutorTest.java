package com.tastyhouse.application.member.referral.service;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.tastyhouse.domain.member.referral.event.ReferralRegisteredEvent;
import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.model.MemberReferralStatus;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.shared.event.DomainEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReferralRewardRetryExecutorTest {

    private static final ReferralId REFERRAL_ID = new ReferralId(31L);
    private static final MemberId REFERRER_ID = MemberId.of(41L);
    private static final MemberId REFEREE_ID = MemberId.of(42L);

    private ReferralRewardCompletionService completionService;
    private DomainEventPublisher domainEventPublisher;
    private ReferralRewardRetryExecutor executor;

    @BeforeEach
    void setUp() {
        completionService = mock(ReferralRewardCompletionService.class);
        domainEventPublisher = mock(DomainEventPublisher.class);
        executor = new ReferralRewardRetryExecutor(completionService, domainEventPublisher);
    }

    @Test
    @DisplayName("보상 대기 추천 관계면 추천 등록 이벤트를 한 번 다시 발행한다")
    void republishesEventWhenPending() {
        MemberReferral pending = MemberReferral.reconstitute(
            REFERRAL_ID.value(), REFERRER_ID, REFEREE_ID, MemberReferralStatus.PENDING, null
        );
        when(completionService.lockPending(REFERRAL_ID)).thenReturn(Optional.of(pending));

        boolean requested = executor.requestRetryInNewTx(REFERRAL_ID);

        assertThat(requested).isTrue();
        ArgumentCaptor<ReferralRegisteredEvent> event = ArgumentCaptor.forClass(ReferralRegisteredEvent.class);
        verify(domainEventPublisher).publish(event.capture());
        assertThat(event.getValue().referralId()).isEqualTo(REFERRAL_ID);
        assertThat(event.getValue().referrerId()).isEqualTo(REFERRER_ID);
        assertThat(event.getValue().refereeId()).isEqualTo(REFEREE_ID);
    }

    @Test
    @DisplayName("보상 대기가 아니면 이벤트를 발행하지 않는다")
    void doesNotPublishWhenNotPending() {
        when(completionService.lockPending(REFERRAL_ID)).thenReturn(Optional.empty());

        boolean requested = executor.requestRetryInNewTx(REFERRAL_ID);

        assertThat(requested).isFalse();
        verifyNoInteractions(domainEventPublisher);
    }
}
