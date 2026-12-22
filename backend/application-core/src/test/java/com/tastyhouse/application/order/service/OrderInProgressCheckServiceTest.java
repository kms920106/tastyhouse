package com.tastyhouse.application.order.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OrderInProgressCheckServiceTest {

    private static final MemberId MEMBER_ID = MemberId.of(7L);

    private OrderLoadPort orderLoadPort;
    private OrderInProgressCheckService service;

    @BeforeEach
    void setUp() {
        orderLoadPort = mock(OrderLoadPort.class);
        service = new OrderInProgressCheckService(orderLoadPort);
    }

    @Test
    @DisplayName("진행 중 주문이 있으면 409 WITHDRAWAL_ORDER_IN_PROGRESS로 거절한다")
    void rejectsWhenInProgressOrderExists() {
        when(orderLoadPort.existsInProgressByMemberId(MEMBER_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.validateNoInProgressOrder(MEMBER_ID))
            .isInstanceOf(ApplicationException.class)
            .satisfies(e -> assertThat(((ApplicationException) e).getErrorCode())
                .isEqualTo(ApplicationErrorCode.WITHDRAWAL_ORDER_IN_PROGRESS));
    }

    @Test
    @DisplayName("진행 중 주문이 없으면 통과한다")
    void passesWhenNoInProgressOrder() {
        when(orderLoadPort.existsInProgressByMemberId(MEMBER_ID)).thenReturn(false);

        assertThatCode(() -> service.validateNoInProgressOrder(MEMBER_ID)).doesNotThrowAnyException();
    }
}
