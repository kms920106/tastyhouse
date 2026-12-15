package com.tastyhouse.application.member.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.member.model.MemberGrade;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.MemberReviewCount;
import com.tastyhouse.application.member.port.out.MemberReviewCountPort;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.member.port.out.write.MemberSavePort;

@Service
public class GradeSettlementService {

    private static final LocalDateTime ALL_TIME_START = LocalDateTime.of(2000, 1, 1, 0, 0, 0);

    private final MemberReviewCountPort memberReviewCountPort;
    private final MemberLoadPort memberLoadPort;
    private final MemberSavePort memberSavePort;

    public GradeSettlementService(
        MemberReviewCountPort memberReviewCountPort,
        MemberLoadPort memberLoadPort,
        MemberSavePort memberSavePort
    ) {
        this.memberReviewCountPort = memberReviewCountPort;
        this.memberLoadPort = memberLoadPort;
        this.memberSavePort = memberSavePort;
    }

    public long settleAll(LocalDateTime now) {
        List<MemberReviewCount> reviewCounts =
            memberReviewCountPort.countReviewsByMemberWithPeriod(ALL_TIME_START, now);

        Map<MemberGrade, List<Long>> gradeGroups = groupMembersByGrade(reviewCounts);
        addDemotedMembers(gradeGroups, reviewCounts);

        long totalUpdated = 0;
        for (Map.Entry<MemberGrade, List<Long>> entry : gradeGroups.entrySet()) {
            List<Long> memberIds = entry.getValue();
            if (!memberIds.isEmpty()) {
                totalUpdated += memberSavePort.bulkUpdateGrade(memberIds, entry.getKey());
            }
        }

        return totalUpdated;
    }

    private void addDemotedMembers(
        Map<MemberGrade, List<Long>> gradeGroups,
        List<MemberReviewCount> reviewCounts
    ) {
        Set<Long> countedMemberIds = new HashSet<>();
        for (MemberReviewCount reviewCount : reviewCounts) {
            countedMemberIds.add(reviewCount.memberId());
        }

        for (Long memberId : memberLoadPort.findIdsByGradeNot(MemberGrade.NEWCOMER)) {
            if (!countedMemberIds.contains(memberId)) {
                gradeGroups.get(MemberGrade.NEWCOMER).add(memberId);
            }
        }
    }

    private Map<MemberGrade, List<Long>> groupMembersByGrade(List<MemberReviewCount> reviewCounts) {
        Map<MemberGrade, List<Long>> gradeGroups = new EnumMap<>(MemberGrade.class);
        for (MemberGrade grade : MemberGrade.values()) {
            gradeGroups.put(grade, new ArrayList<>());
        }

        for (MemberReviewCount reviewCount : reviewCounts) {
            MemberGrade grade = MemberGrade.fromReviewCount(reviewCount.reviewCount().intValue());
            gradeGroups.get(grade).add(MemberId.of(reviewCount.memberId()).value());
        }

        return gradeGroups;
    }
}
