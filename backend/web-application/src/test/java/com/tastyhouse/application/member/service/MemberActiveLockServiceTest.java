package com.tastyhouse.application.member.service;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.exception.WebErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemberActiveLockServiceTest {

    private static final MemberId MEMBER_ID = MemberId.of(7L);

    private MemberLoadPort memberLoadPort;
    private MemberActiveLockService service;

    @BeforeEach
    void setUp() {
        memberLoadPort = mock(MemberLoadPort.class);
        service = new MemberActiveLockService(memberLoadPort);
    }

    @Test
    @DisplayName("탈퇴 회원이면 409 PAYMENT_MEMBER_WITHDRAWN으로 거절한다")
    void rejectsWithdrawnMember() {
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member(MemberStatus.DELETED)));

        assertThatThrownBy(() -> service.lockActive(MEMBER_ID))
            .isInstanceOf(ApplicationException.class)
            .satisfies(e -> assertThat(((ApplicationException) e).getErrorCode())
                .isEqualTo(WebErrorCode.PAYMENT_MEMBER_WITHDRAWN));
    }

    @Test
    @DisplayName("활성 회원이면 잠금 조회로 읽고 통과한다")
    void passesActiveMemberWithLockedRead() {
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member(MemberStatus.ACTIVE)));

        assertThatCode(() -> service.lockActive(MEMBER_ID)).doesNotThrowAnyException();
        verify(memberLoadPort).findByIdForUpdate(MEMBER_ID);
        verify(memberLoadPort, never()).findById(any());
    }

    @Test
    @DisplayName("정지 회원은 이번 범위가 아니므로 통과한다")
    void passesSuspendedMember() {
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member(MemberStatus.SUSPENDED)));

        assertThatCode(() -> service.lockActive(MEMBER_ID)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("회원이 없으면 404 MEMBER_NOT_FOUND로 거절한다")
    void rejectsMissingMember() {
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.lockActive(MEMBER_ID))
            .isInstanceOf(ResourceNotFoundException.class)
            .satisfies(e -> assertThat(((ResourceNotFoundException) e).getErrorCode())
                .isEqualTo(ApplicationErrorCode.MEMBER_NOT_FOUND));
    }

    private static Member member(MemberStatus status) {
        return Member.reconstitute(
            MEMBER_ID.value(), "user", "pw", "nick", "name", null, null, null,
            null, null, null, false, false, false, status, null, null
        );
    }
}
