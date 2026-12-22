package com.tastyhouse.application.member.referral.service;

import java.util.Optional;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.model.MemberReferralStatus;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.application.member.referral.port.out.write.MemberReferralLoadPort;
import com.tastyhouse.application.member.referral.port.out.write.MemberReferralSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

@Service
public class ReferralRewardCompletionService {

    private final MemberReferralLoadPort memberReferralLoadPort;
    private final MemberReferralSavePort memberReferralSavePort;

    public ReferralRewardCompletionService(MemberReferralLoadPort memberReferralLoadPort, MemberReferralSavePort memberReferralSavePort) {
        this.memberReferralLoadPort = memberReferralLoadPort;
        this.memberReferralSavePort = memberReferralSavePort;
    }

    public Optional<MemberReferral> lockPending(ReferralId referralId) {
        MemberReferral referral = memberReferralLoadPort.findByIdForUpdate(referralId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.REFERRAL_NOT_FOUND,
                "추천 관계를 찾을 수 없습니다. referralId=" + referralId.value()));

        return referral.getStatus() == MemberReferralStatus.PENDING ? Optional.of(referral) : Optional.empty();
    }

    public void complete(ReferralId referralId) {
        MemberReferral referral = memberReferralLoadPort.findById(referralId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.REFERRAL_NOT_FOUND,
                "추천 관계를 찾을 수 없습니다. referralId=" + referralId.value()));

        referral.reward();
        memberReferralSavePort.save(referral);
    }
}
