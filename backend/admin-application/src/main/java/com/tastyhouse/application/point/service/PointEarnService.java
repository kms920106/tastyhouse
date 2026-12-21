package com.tastyhouse.application.point.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.point.port.in.PointEarnCommand;
import com.tastyhouse.application.point.port.in.PointEarnUseCase;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

@Service
@Transactional
class PointEarnService implements PointEarnUseCase {

    private final MemberLoadPort memberLoadPort;
    private final PointLedgerService pointLedgerService;

    public PointEarnService(MemberLoadPort memberLoadPort, PointLedgerService pointLedgerService) {
        this.memberLoadPort = memberLoadPort;
        this.pointLedgerService = pointLedgerService;
    }

    @Override
    public void earnPoint(PointEarnCommand command) {
        MemberId targetMemberId = MemberId.of(command.memberId());
        ensureMemberExists(targetMemberId);
        pointLedgerService.earnPoints(targetMemberId, command.amount(), command.reason());
    }

    private void ensureMemberExists(MemberId memberId) {
        if (memberLoadPort.findById(memberId).isEmpty()) {
            throw new ResourceNotFoundException(ApplicationErrorCode.MEMBER_NOT_FOUND);
        }
    }
}
