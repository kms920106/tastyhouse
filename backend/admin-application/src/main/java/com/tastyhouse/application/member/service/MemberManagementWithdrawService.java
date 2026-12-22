package com.tastyhouse.application.member.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.member.model.MemberWithdrawalReason;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.member.port.in.MemberManagementWithdrawCommand;
import com.tastyhouse.application.member.port.in.MemberManagementWithdrawUseCase;
import com.tastyhouse.application.order.service.OrderInProgressCheckService;

@Service
@Transactional
class MemberManagementWithdrawService implements MemberManagementWithdrawUseCase {

    private final MemberWithdrawalService memberWithdrawalService;
    private final OrderInProgressCheckService orderInProgressCheckService;

    public MemberManagementWithdrawService(
        MemberWithdrawalService memberWithdrawalService,
        OrderInProgressCheckService orderInProgressCheckService
    ) {
        this.memberWithdrawalService = memberWithdrawalService;
        this.orderInProgressCheckService = orderInProgressCheckService;
    }

    @Override
    public void withdraw(MemberManagementWithdrawCommand command) {
        MemberId memberId = MemberId.of(command.memberId());
        memberWithdrawalService.lockForWithdrawal(memberId);
        orderInProgressCheckService.validateNoInProgressOrder(memberId);
        memberWithdrawalService.withdraw(memberId, MemberWithdrawalReason.from(command.reason()), command.reasonDetail());
    }
}
