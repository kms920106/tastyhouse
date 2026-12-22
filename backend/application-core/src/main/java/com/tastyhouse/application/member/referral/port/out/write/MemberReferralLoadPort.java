package com.tastyhouse.application.member.referral.port.out.write;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.domain.member.vo.MemberId;

public interface MemberReferralLoadPort {

    boolean existsByRefereeId(MemberId refereeId);

    Optional<MemberReferral> findById(ReferralId id);

    Optional<MemberReferral> findByIdForUpdate(ReferralId id);

    List<ReferralId> findAllPendingIdsCreatedBefore(LocalDateTime createdBefore, int limit);
}
