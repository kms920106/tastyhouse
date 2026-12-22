package com.tastyhouse.application.member.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.tastyhouse.domain.member.model.MemberWithdrawalReason;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.in.MemberManagementWithdrawCommand;
import com.tastyhouse.application.order.service.OrderInProgressCheckService;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class MemberManagementWithdrawServiceTest {

    private static final MemberId MEMBER_ID = MemberId.of(7L);

    private MemberWithdrawalService memberWithdrawalService;
    private OrderInProgressCheckService orderInProgressCheckService;
    private MemberManagementWithdrawService service;
    private MemberManagementWithdrawCommand command;

    @BeforeEach
    void setUp() {
        memberWithdrawalService = mock(MemberWithdrawalService.class);
        orderInProgressCheckService = mock(OrderInProgressCheckService.class);
        service = new MemberManagementWithdrawService(memberWithdrawalService, orderInProgressCheckService);
        command = new MemberManagementWithdrawCommand(MEMBER_ID.value(), "OTHER", "기타 사유");
    }

    @Test
    @DisplayName("회원 행을 먼저 잠근 뒤 진행 중 주문을 검사하고 그다음 탈퇴한다(잠금 뒤 첫 일반 조회가 주문 검사여야 한다)")
    void locksMemberBeforeCheckingOrdersThenWithdraws() {
        service.withdraw(command);

        InOrder order = inOrder(memberWithdrawalService, orderInProgressCheckService);
        order.verify(memberWithdrawalService).lockForWithdrawal(MEMBER_ID);
        order.verify(orderInProgressCheckService).validateNoInProgressOrder(MEMBER_ID);
        order.verify(memberWithdrawalService).withdraw(MEMBER_ID, MemberWithdrawalReason.OTHER, "기타 사유");
    }

    @Test
    @DisplayName("진행 중 주문이 있으면 탈퇴 처리를 호출하지 않는다")
    void doesNotWithdrawWhenOrderInProgress() {
        doThrow(new ApplicationException(ApplicationErrorCode.WITHDRAWAL_ORDER_IN_PROGRESS))
            .when(orderInProgressCheckService).validateNoInProgressOrder(MEMBER_ID);

        assertThatThrownBy(() -> service.withdraw(command)).isInstanceOf(ApplicationException.class);

        verify(memberWithdrawalService, never()).withdraw(any(), any(), any());
    }
}
