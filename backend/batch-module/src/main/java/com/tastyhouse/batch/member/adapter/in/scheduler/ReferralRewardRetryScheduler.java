package com.tastyhouse.batch.member.adapter.in.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tastyhouse.application.member.referral.port.in.RetryReferralRewardsUseCase;

@Component
class ReferralRewardRetryScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReferralRewardRetryScheduler.class);

    private final RetryReferralRewardsUseCase retryReferralRewardsUseCase;

    public ReferralRewardRetryScheduler(RetryReferralRewardsUseCase retryReferralRewardsUseCase) {
        this.retryReferralRewardsUseCase = retryReferralRewardsUseCase;
    }

    @Scheduled(cron = "${member.referral-reward-retry.cron:0 7/10 * * * *}")
    public void retryReferralRewards() {
        log.debug("=== 추천 보상 재처리 스케줄러 시작 ===");

        try {
            retryReferralRewardsUseCase.retryReferralRewards();
            log.debug("=== 추천 보상 재처리 스케줄러 완료 ===");
        } catch (Exception e) {
            log.error("추천 보상 재처리 중 오류 발생", e);
        }
    }
}
