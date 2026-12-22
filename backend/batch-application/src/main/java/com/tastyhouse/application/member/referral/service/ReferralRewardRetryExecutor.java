package com.tastyhouse.application.member.referral.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.member.referral.event.ReferralRegisteredEvent;
import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.application.shared.event.DomainEventPublisher;

@Component
class ReferralRewardRetryExecutor {

    private final ReferralRewardCompletionService referralRewardCompletionService;
    private final DomainEventPublisher domainEventPublisher;

    public ReferralRewardRetryExecutor(
        ReferralRewardCompletionService referralRewardCompletionService,
        DomainEventPublisher domainEventPublisher
    ) {
        this.referralRewardCompletionService = referralRewardCompletionService;
        this.domainEventPublisher = domainEventPublisher;
    }

    @Transactional
    public boolean requestRetryInNewTx(ReferralId referralId) {
        Optional<MemberReferral> pending = referralRewardCompletionService.lockPending(referralId);
        if (pending.isEmpty()) {
            return false;
        }
        MemberReferral referral = pending.get();
        ReferralRegisteredEvent event = new ReferralRegisteredEvent(
            referralId, referral.getReferrerId(), referral.getRefereeId(), LocalDateTime.now()
        );
        domainEventPublisher.publish(event);
        return true;
    }
}
