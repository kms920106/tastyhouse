package com.tastyhouse.application.member.service;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.member.model.MemberWithdrawalReason;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.member.port.out.write.MemberSavePort;
import com.tastyhouse.application.member.port.out.write.MemberWithdrawalSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemberWithdrawalServiceTest {

    private static final MemberId MEMBER_ID = MemberId.of(7L);

    private MemberLoadPort memberLoadPort;
    private MemberSavePort memberSavePort;
    private MemberWithdrawalSavePort memberWithdrawalSavePort;
    private MemberWithdrawalService service;

    @BeforeEach
    void setUp() {
        memberLoadPort = mock(MemberLoadPort.class);
        memberSavePort = mock(MemberSavePort.class);
        memberWithdrawalSavePort = mock(MemberWithdrawalSavePort.class);
        service = new MemberWithdrawalService(
            memberLoadPort, memberSavePort, memberWithdrawalSavePort, mock(DomainEventPublisher.class)
        );
    }

    @Test
    @DisplayName("탈퇴 처리는 회원을 잠금 조회로 읽어 DELETED로 저장한다")
    void withdrawReadsMemberWithLock() {
        Member member = member(MemberStatus.ACTIVE);
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member));

        service.withdraw(MEMBER_ID, MemberWithdrawalReason.OTHER, "기타 사유");

        assertThat(member.getMemberStatus()).isEqualTo(MemberStatus.DELETED);
        verify(memberSavePort).save(member);
        verify(memberWithdrawalSavePort).save(any());
        verify(memberLoadPort, never()).findById(any());
    }

    @Test
    @DisplayName("탈퇴 잠금은 회원 행을 잠금 조회로 읽는다")
    void lockForWithdrawalReadsWithLock() {
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member(MemberStatus.ACTIVE)));

        service.lockForWithdrawal(MEMBER_ID);

        verify(memberLoadPort).findByIdForUpdate(MEMBER_ID);
        verify(memberSavePort, never()).save(any());
    }

    @Test
    @DisplayName("탈퇴 잠금 대상 회원이 없으면 404 MEMBER_NOT_FOUND로 거절한다")
    void lockForWithdrawalRejectsMissingMember() {
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.lockForWithdrawal(MEMBER_ID))
            .isInstanceOf(ResourceNotFoundException.class)
            .satisfies(e -> assertThat(((ResourceNotFoundException) e).getErrorCode())
                .isEqualTo(ApplicationErrorCode.MEMBER_NOT_FOUND));
    }

    @Test
    @DisplayName("이미 탈퇴한 회원이면 진행 중 주문 검사보다 먼저 409 ALREADY_WITHDRAWN으로 거절한다")
    void lockForWithdrawalRejectsAlreadyWithdrawnMember() {
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member(MemberStatus.DELETED)));

        assertThatThrownBy(() -> service.lockForWithdrawal(MEMBER_ID))
            .isInstanceOf(DomainException.class)
            .satisfies(e -> assertThat(((DomainException) e).getErrorCode())
                .isEqualTo(DomainErrorCode.ALREADY_WITHDRAWN));
    }

    private static Member member(MemberStatus status) {
        return Member.reconstitute(
            MEMBER_ID.value(), "user", "pw", "nick", "name", null, null, null,
            null, null, null, false, false, false, status, null, null
        );
    }
}
