package com.tastyhouse.application.point.service;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.point.port.in.PointEarnCommand;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PointEarnServiceTest {

    private static final long MEMBER_ID = 1234L;

    private final MemberLoadPort memberLoadPort = mock(MemberLoadPort.class);
    private final PointLedgerService pointLedgerService = mock(PointLedgerService.class);
    private final PointEarnService service = new PointEarnService(memberLoadPort, pointLedgerService);

    @Test
    @DisplayName("회원이 있으면: 원장 적립을 회원 id·금액·사유 그대로 한 번 호출한다")
    void earnPoint_delegatesToLedgerWhenMemberExists() {
        given(memberLoadPort.findById(MemberId.of(MEMBER_ID))).willReturn(Optional.of(mock(Member.class)));

        service.earnPoint(new PointEarnCommand(MEMBER_ID, 500, "보상"));

        verify(pointLedgerService).earnPoints(MemberId.of(MEMBER_ID), 500, "보상");
    }

    @Test
    @DisplayName("회원이 없으면: MEMBER_NOT_FOUND로 거절하고 원장을 호출하지 않는다")
    void earnPoint_rejectsMissingMember() {
        given(memberLoadPort.findById(MemberId.of(MEMBER_ID))).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.earnPoint(new PointEarnCommand(MEMBER_ID, 500, "보상")))
            .isInstanceOf(ResourceNotFoundException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.MEMBER_NOT_FOUND);

        verifyNoInteractions(pointLedgerService);
    }
}
