package com.tastyhouse.application.member.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberGrade;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.MemberReviewCount;
import com.tastyhouse.application.member.port.out.MemberReviewCountPort;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.member.port.out.write.MemberSavePort;

import static org.assertj.core.api.Assertions.assertThat;

class GradeSettlementServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 15, 3, 30);

    @Test
    @DisplayName("등급 경계값 직전·정확값·직후 리뷰 수를 각각 알맞은 등급으로 판정한다")
    void settleAll_assignsGradeAtBoundaries() {
        MemberReviewCountPortFake port = new MemberReviewCountPortFake(List.of(
            reviewCount(1L, 0L),
            reviewCount(2L, 99L),
            reviewCount(3L, 100L),
            reviewCount(4L, 499L),
            reviewCount(5L, 500L),
            reviewCount(6L, 700L),
            reviewCount(7L, 999L),
            reviewCount(8L, 1000L),
            reviewCount(9L, 5000L)
        ));
        MemberPersistenceFake repository = new MemberPersistenceFake();
        GradeSettlementService service = new GradeSettlementService(port, repository, repository);

        service.settleAll(NOW);

        assertThat(repository.updatedIdsByGrade.get(MemberGrade.NEWCOMER)).containsExactly(1L, 2L);
        assertThat(repository.updatedIdsByGrade.get(MemberGrade.ACTIVE)).containsExactly(3L, 4L);
        assertThat(repository.updatedIdsByGrade.get(MemberGrade.INSIDER)).containsExactly(5L);
        assertThat(repository.updatedIdsByGrade.get(MemberGrade.GOURMET)).containsExactly(6L, 7L);
        assertThat(repository.updatedIdsByGrade.get(MemberGrade.TEHA)).containsExactly(8L, 9L);
    }

    @Test
    @DisplayName("등급이 상승·유지·강등되는 회원이 섞여 있어도 리뷰 수 기준 등급으로 재산정한다")
    void settleAll_recalculatesRegardlessOfCurrentGrade() {
        MemberReviewCountPortFake port = new MemberReviewCountPortFake(List.of(
            reviewCount(11L, 500L),
            reviewCount(22L, 100L),
            reviewCount(33L, 10L)
        ));
        MemberPersistenceFake repository = new MemberPersistenceFake();
        GradeSettlementService service = new GradeSettlementService(port, repository, repository);

        service.settleAll(NOW);

        assertThat(repository.updatedIdsByGrade.get(MemberGrade.INSIDER)).containsExactly(11L);
        assertThat(repository.updatedIdsByGrade.get(MemberGrade.ACTIVE)).containsExactly(22L);
        assertThat(repository.updatedIdsByGrade.get(MemberGrade.NEWCOMER)).containsExactly(33L);
    }

    @Test
    @DisplayName("전체 기간(2000-01-01 ~ 현재 시각)으로 리뷰 수를 조회한다")
    void settleAll_queriesAllTimePeriod() {
        MemberReviewCountPortFake port = new MemberReviewCountPortFake(List.of());
        GradeSettlementService service = new GradeSettlementService(port, new MemberPersistenceFake(), new MemberPersistenceFake());

        service.settleAll(NOW);

        assertThat(port.requestedStartDate).isEqualTo(LocalDateTime.of(2000, 1, 1, 0, 0, 0));
        assertThat(port.requestedEndDate).isEqualTo(NOW);
    }

    @Test
    @DisplayName("갱신 대상이 없는 등급은 일괄 갱신을 호출하지 않고, 갱신된 회원 수를 합산해 반환한다")
    void settleAll_skipsEmptyGradesAndSumsUpdatedCount() {
        MemberReviewCountPortFake port = new MemberReviewCountPortFake(List.of(
            reviewCount(1L, 0L),
            reviewCount(2L, 1000L)
        ));
        MemberPersistenceFake repository = new MemberPersistenceFake();
        GradeSettlementService service = new GradeSettlementService(port, repository, repository);

        long updated = service.settleAll(NOW);

        assertThat(updated).isEqualTo(2);
        assertThat(repository.updatedIdsByGrade.keySet())
            .containsExactlyInAnyOrder(MemberGrade.NEWCOMER, MemberGrade.TEHA);
    }

    @Test
    @DisplayName("리뷰 작성 회원도 상위 등급 회원도 없으면 아무 등급도 갱신하지 않는다")
    void settleAll_doesNothingWhenNoReviewCounts() {
        MemberPersistenceFake repository = new MemberPersistenceFake();
        GradeSettlementService service = new GradeSettlementService(
            new MemberReviewCountPortFake(List.of()), repository, repository);

        long updated = service.settleAll(NOW);

        assertThat(updated).isZero();
        assertThat(repository.updatedIdsByGrade).isEmpty();
    }

    @Test
    @DisplayName("집계 목록에 없는 상위 등급 회원은 신입으로 강등한다")
    void settleAll_demotesUpperGradeMemberWithoutReviews() {
        MemberPersistenceFake repository = new MemberPersistenceFake();
        repository.upperGradeMemberIds = List.of(50L);
        GradeSettlementService service = new GradeSettlementService(
            new MemberReviewCountPortFake(List.of(reviewCount(1L, 5L))), repository, repository);

        service.settleAll(NOW);

        assertThat(repository.updatedIdsByGrade.get(MemberGrade.NEWCOMER)).containsExactly(1L, 50L);
    }

    @Test
    @DisplayName("집계 목록에 있는 상위 등급 회원은 강등 대상에 중복으로 들어가지 않는다")
    void settleAll_doesNotDuplicateCountedMember() {
        MemberPersistenceFake repository = new MemberPersistenceFake();
        repository.upperGradeMemberIds = List.of(3L);
        GradeSettlementService service = new GradeSettlementService(
            new MemberReviewCountPortFake(List.of(reviewCount(3L, 100L))), repository, repository);

        service.settleAll(NOW);

        assertThat(repository.updatedIdsByGrade.get(MemberGrade.ACTIVE)).containsExactly(3L);
        assertThat(repository.updatedIdsByGrade.get(MemberGrade.NEWCOMER)).isNull();
    }

    @Test
    @DisplayName("리뷰 집계가 비어도 상위 등급 회원은 모두 신입으로 갱신한다")
    void settleAll_demotesAllWhenReviewCountsEmpty() {
        MemberPersistenceFake repository = new MemberPersistenceFake();
        repository.upperGradeMemberIds = List.of(7L, 8L);
        GradeSettlementService service = new GradeSettlementService(
            new MemberReviewCountPortFake(List.of()), repository, repository);

        service.settleAll(NOW);

        assertThat(repository.updatedIdsByGrade.get(MemberGrade.NEWCOMER)).containsExactly(7L, 8L);
    }

    @Test
    @DisplayName("반환값은 집계 회원 갱신 수와 강등 인원의 합이다")
    void settleAll_returnsSumIncludingDemoted() {
        MemberPersistenceFake repository = new MemberPersistenceFake();
        repository.upperGradeMemberIds = List.of(50L, 51L);
        GradeSettlementService service = new GradeSettlementService(
            new MemberReviewCountPortFake(List.of(reviewCount(1L, 0L))), repository, repository);

        long updated = service.settleAll(NOW);

        assertThat(updated).isEqualTo(3);
    }

    @Test
    @DisplayName("상위 등급 회원은 신입 등급을 제외하고 조회한다")
    void settleAll_queriesMembersWithGradeNotNewcomer() {
        MemberPersistenceFake repository = new MemberPersistenceFake();
        GradeSettlementService service = new GradeSettlementService(
            new MemberReviewCountPortFake(List.of()), repository, repository);

        service.settleAll(NOW);

        assertThat(repository.requestedGrade).isEqualTo(MemberGrade.NEWCOMER);
    }

    private static MemberReviewCount reviewCount(long memberId, long count) {
        return MemberReviewCount.of(memberId, count);
    }

    private static class MemberReviewCountPortFake implements MemberReviewCountPort {

        private final List<MemberReviewCount> reviewCounts;

        private LocalDateTime requestedStartDate;
        private LocalDateTime requestedEndDate;

        private MemberReviewCountPortFake(List<MemberReviewCount> reviewCounts) {
            this.reviewCounts = reviewCounts;
        }

        @Override
        public List<MemberReviewCount> countReviewsByMemberWithPeriod(
            LocalDateTime startDate,
            LocalDateTime endDate
        ) {
            this.requestedStartDate = startDate;
            this.requestedEndDate = endDate;
            return reviewCounts;
        }
    }

    private static class MemberPersistenceFake implements MemberLoadPort, MemberSavePort {

        private final Map<MemberGrade, List<Long>> updatedIdsByGrade = new EnumMap<>(MemberGrade.class);
        private List<Long> upperGradeMemberIds = List.of();
        private MemberGrade requestedGrade;

        @Override
        public List<Long> findIdsByGradeNot(MemberGrade grade) {
            this.requestedGrade = grade;
            return upperGradeMemberIds;
        }

        @Override
        public long bulkUpdateGrade(List<Long> memberIds, MemberGrade grade) {
            updatedIdsByGrade.computeIfAbsent(grade, key -> new ArrayList<>()).addAll(memberIds);
            return memberIds.size();
        }

        @Override
        public Optional<Member> findById(MemberId memberId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Member> findByIdForUpdate(MemberId memberId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Member> findByUsername(String username) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByUsername(String username) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByNickname(String nickname) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Member> findByNickname(String nickname) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsByPhoneNumberAndStatusNot(String phoneNumber, MemberStatus memberStatus) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Member> findByPhoneNumberAndStatusNot(String phoneNumber, MemberStatus memberStatus) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Member save(Member member) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Member saveImmediately(Member member) {
            throw new UnsupportedOperationException();
        }
    }
}
