package com.tastyhouse.testsupport.member.referral.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.model.MemberReferralStatus;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.referral.port.out.write.MemberReferralLoadPort;
import com.tastyhouse.application.member.referral.port.out.write.MemberReferralSavePort;

public class FakeMemberReferralPersistence implements MemberReferralLoadPort, MemberReferralSavePort {

    private final Map<Long, MemberReferral> referrals = new HashMap<>();
    private long sequence = 0L;

    @Override
    public boolean existsByRefereeId(MemberId refereeId) {
        return referrals.values().stream().anyMatch(referral -> referral.getRefereeId().equals(refereeId));
    }

    @Override
    public Optional<MemberReferral> findById(ReferralId id) {
        return Optional.ofNullable(referrals.get(id.value()));
    }

    @Override
    public Optional<MemberReferral> findByIdForUpdate(ReferralId id) {
        return findById(id);
    }

    @Override
    public List<ReferralId> findAllPendingIdsCreatedBefore(LocalDateTime createdBefore, int limit) {
        return referrals.values().stream()
            .filter(referral -> referral.getStatus() == MemberReferralStatus.PENDING)
            .filter(referral -> referral.getCreatedAt() != null && referral.getCreatedAt().isBefore(createdBefore))
            .sorted(Comparator.comparing(MemberReferral::getId))
            .limit(limit)
            .map(referral -> new ReferralId(referral.getId()))
            .toList();
    }

    @Override
    public MemberReferral save(MemberReferral referral) {
        if (referral.getId() != null) {
            referrals.put(referral.getId(), referral);
            return referral;
        }

        MemberReferral persisted = MemberReferral.reconstitute(
            ++sequence,
            referral.getReferrerId(),
            referral.getRefereeId(),
            referral.getStatus(),
            null
        );
        referrals.put(persisted.getId(), persisted);
        return persisted;
    }
}
