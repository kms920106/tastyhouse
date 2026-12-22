package com.tastyhouse.application.order.service;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

@Service
public class OrderInProgressCheckService {

    private final OrderLoadPort orderLoadPort;

    public OrderInProgressCheckService(OrderLoadPort orderLoadPort) {
        this.orderLoadPort = orderLoadPort;
    }

    public void validateNoInProgressOrder(MemberId memberId) {
        if (orderLoadPort.existsInProgressByMemberId(memberId)) {
            throw new ApplicationException(ApplicationErrorCode.WITHDRAWAL_ORDER_IN_PROGRESS);
        }
    }
}
