package com.tastyhouse.application.member.referral.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.member.referral.model.MemberReferral;
import com.tastyhouse.domain.member.referral.model.MemberReferralStatus;
import com.tastyhouse.domain.member.referral.vo.ReferralId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.testsupport.member.referral.service.FakeMemberReferralPersistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReferralRewardCompletionServiceTest {

    private final FakeMemberReferralPersistence referralPersistence = new FakeMemberReferralPersistence();
    private final ReferralRewardCompletionService service =
        new ReferralRewardCompletionService(referralPersistence, referralPersistence);

    @Test
    @DisplayName("보상 완료 전이는 REWARDED로 바꾼 결과를 저장까지 반영한다")
    void completesAndPersists() {
        MemberReferral saved = referralPersistence.save(
            MemberReferral.register(MemberId.of(101L), MemberId.of(202L))
        );

        service.complete(saved.getReferralId());

        assertThat(referralPersistence.findById(saved.getReferralId()).orElseThrow().getStatus())
            .as("전이 후 save를 호출하지 않으면 변경이 유실된다")
            .isEqualTo(MemberReferralStatus.REWARDED);
    }

    @Test
    @DisplayName("이미 보상 완료된 추천 관계를 다시 전이시키면 거절한다")
    void rejectsDuplicateCompletion() {
        MemberReferral saved = referralPersistence.save(
            MemberReferral.register(MemberId.of(101L), MemberId.of(202L))
        );
        service.complete(saved.getReferralId());

        assertThatThrownBy(() -> service.complete(saved.getReferralId()))
            .as("중복 전이가 조용히 통과하면 재처리 시 이중 적립을 감지할 수 없다")
            .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("존재하지 않는 추천 관계면 REFERRAL_NOT_FOUND로 실패한다")
    void rejectsUnknownReferral() {
        assertThatThrownBy(() -> service.complete(new ReferralId(999L)))
            .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("보상 대기 추천 관계를 잠그면 그 관계를 돌려준다")
    void lockPendingReturnsPendingReferral() {
        MemberReferral saved = referralPersistence.save(
            MemberReferral.register(MemberId.of(101L), MemberId.of(202L))
        );

        assertThat(service.lockPending(saved.getReferralId()))
            .map(MemberReferral::getStatus)
            .contains(MemberReferralStatus.PENDING);
    }

    @Test
    @DisplayName("이미 보상 완료된 추천 관계를 잠그면 비어 있는 결과를 돌려준다")
    void lockPendingReturnsEmptyWhenRewarded() {
        MemberReferral saved = referralPersistence.save(
            MemberReferral.register(MemberId.of(101L), MemberId.of(202L))
        );
        service.complete(saved.getReferralId());

        assertThat(service.lockPending(saved.getReferralId()))
            .as("보상 완료 관계를 대기로 보면 재처리가 같은 보상을 한 번 더 적립한다")
            .isEmpty();
    }

    @Test
    @DisplayName("취소된 추천 관계를 잠그면 비어 있는 결과를 돌려준다")
    void lockPendingReturnsEmptyWhenCancelled() {
        MemberReferral referral = MemberReferral.register(MemberId.of(101L), MemberId.of(202L));
        MemberReferral saved = referralPersistence.save(referral);
        saved.cancel();
        referralPersistence.save(saved);

        assertThat(service.lockPending(saved.getReferralId())).isEmpty();
    }

    @Test
    @DisplayName("존재하지 않는 추천 관계를 잠그면 REFERRAL_NOT_FOUND로 실패한다")
    void lockPendingRejectsUnknownReferral() {
        assertThatThrownBy(() -> service.lockPending(new ReferralId(999L)))
            .isInstanceOf(ResourceNotFoundException.class)
            .extracting(exception -> ((ResourceNotFoundException) exception).getErrorCode())
            .isEqualTo(ApplicationErrorCode.REFERRAL_NOT_FOUND);
    }
}
