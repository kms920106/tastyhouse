package com.tastyhouse.application.member.referral.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.model.MemberReferralStatus;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.application.member.referral.port.in.RetryReferralRewardsUseCase;
import com.tastyhouse.application.member.referral.port.out.write.MemberReferralLoadPort;

@Service
class ReferralRewardRetrySchedulerService implements RetryReferralRewardsUseCase {

    private static final Logger log = LoggerFactory.getLogger(ReferralRewardRetrySchedulerService.class);

    private static final int SETTLE_MINUTES = 5;

    private static final int BATCH_LIMIT = 100;

    private final MemberReferralLoadPort memberReferralLoadPort;
    private final ReferralRewardRetryExecutor referralRewardRetryExecutor;

    public ReferralRewardRetrySchedulerService(
        MemberReferralLoadPort memberReferralLoadPort,
        ReferralRewardRetryExecutor referralRewardRetryExecutor
    ) {
        this.memberReferralLoadPort = memberReferralLoadPort;
        this.referralRewardRetryExecutor = referralRewardRetryExecutor;
    }

    @Override
    public void retryReferralRewards() {
        LocalDateTime createdBefore = LocalDateTime.now().minusMinutes(SETTLE_MINUTES);

        List<ReferralId> referralIds = memberReferralLoadPort.findAllPendingIdsCreatedBefore(createdBefore, BATCH_LIMIT);
        if (referralIds.isEmpty()) {
            log.debug("추천 보상 재처리 대상 없음: createdBefore={}", createdBefore);
            return;
        }

        int rewarded = 0;
        int skipped = 0;
        int failed = 0;
        for (ReferralId referralId : referralIds) {
            boolean requested;
            try {
                requested = referralRewardRetryExecutor.requestRetryInNewTx(referralId);
            } catch (Exception e) {
                failed++;
                log.error("추천 보상 재처리 요청 실패: referralId={}", referralId.value(), e);
                continue;
            }
            if (!requested) {
                skipped++;
                continue;
            }
            if (isStillPending(referralId)) {
                failed++;
                log.error("추천 보상 재처리 후에도 보상 대기로 남음: referralId={}", referralId.value());
                continue;
            }
            rewarded++;
        }

        log.info("추천 보상 재처리 완료: createdBefore={}, 대상 {} 건, 지급 {} 건, 보상 대기 아님 {} 건, 실패 {} 건",
            createdBefore, referralIds.size(), rewarded, skipped, failed);
    }

    private boolean isStillPending(ReferralId referralId) {
        return memberReferralLoadPort.findById(referralId)
            .map(MemberReferral::getStatus)
            .filter(status -> status == MemberReferralStatus.PENDING)
            .isPresent();
    }
}
