package com.tastyhouse.application.member.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.tastyhouse.application.member.port.in.MemberWithdrawCommand;
import com.tastyhouse.application.member.port.in.MemberWithdrawUseCase;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class MemberWithdrawWithLogoutServiceTest {

    private static final String BEARER = "Bearer access-token";

    private MemberWithdrawUseCase memberWithdrawUseCase;
    private MemberAuthService memberAuthService;
    private MemberWithdrawWithLogoutService service;
    private MemberWithdrawCommand command;

    @BeforeEach
    void setUp() {
        memberWithdrawUseCase = mock(MemberWithdrawUseCase.class);
        memberAuthService = mock(MemberAuthService.class);
        service = new MemberWithdrawWithLogoutService(memberWithdrawUseCase, memberAuthService);
        command = new MemberWithdrawCommand(7L, "OTHER", null);
    }

    @Test
    @DisplayName("탈퇴 처리 뒤에 세션(access 블랙리스트·refresh 삭제)을 무효화한다")
    void withdrawsThenInvalidatesSession() {
        service.withdrawMember(command, BEARER);

        InOrder order = inOrder(memberWithdrawUseCase, memberAuthService);
        order.verify(memberWithdrawUseCase).withdraw(command);
        order.verify(memberAuthService).invalidateSession(BEARER);
    }

    @Test
    @DisplayName("탈퇴 처리가 실패하면 세션을 건드리지 않는다")
    void doesNotInvalidateSessionWhenWithdrawFails() {
        doThrow(new ApplicationException(ApplicationErrorCode.INVALID_INPUT)).when(memberWithdrawUseCase).withdraw(command);

        assertThatThrownBy(() -> service.withdrawMember(command, BEARER))
            .isInstanceOf(ApplicationException.class);
        verify(memberAuthService, never()).invalidateSession(anyString());
    }

    @Test
    @DisplayName("진행 중 주문으로 탈퇴가 거절되면 세션을 무효화하지 않아 고객이 주문을 처리한 뒤 다시 탈퇴할 수 있다")
    void doesNotInvalidateSessionWhenOrderInProgress() {
        doThrow(new ApplicationException(ApplicationErrorCode.WITHDRAWAL_ORDER_IN_PROGRESS))
            .when(memberWithdrawUseCase).withdraw(command);

        assertThatThrownBy(() -> service.withdrawMember(command, BEARER))
            .isInstanceOf(ApplicationException.class);
        verify(memberAuthService, never()).invalidateSession(anyString());
    }
}
