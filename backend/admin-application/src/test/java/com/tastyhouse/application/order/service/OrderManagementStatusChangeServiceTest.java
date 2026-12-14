package com.tastyhouse.application.order.service;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.application.order.port.in.OrderManagementStatusTransitionUseCase;
import com.tastyhouse.application.order.port.in.OrderStatusChangeCommand;
import com.tastyhouse.application.payment.port.in.PaymentManagementCancelCommand;
import com.tastyhouse.application.payment.port.in.PaymentManagementCancelUseCase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OrderManagementStatusChangeServiceTest {

    private final OrderManagementStatusTransitionUseCase transitionUseCase = mock(OrderManagementStatusTransitionUseCase.class);
    private final PaymentManagementCancelUseCase cancelUseCase = mock(PaymentManagementCancelUseCase.class);
    private final OrderManagementStatusChangeService service = new OrderManagementStatusChangeService(transitionUseCase, cancelUseCase);

    @Test
    @DisplayName("취소 요청: CANCELLED는 상태만 바꾸지 않고 결제 취소 흐름으로 위임한다")
    void changeStatus_delegatesCancelledToPaymentCancel() {
        service.changeStatus(new OrderStatusChangeCommand(100L, "CANCELLED"));

        verify(cancelUseCase).cancelByOrder(PaymentManagementCancelCommand.of(100L));
        verify(transitionUseCase, never()).changeStatus(any());
    }

    @Test
    @DisplayName("그 밖의 상태: 접수·확인·준비 중·완료는 기존처럼 상태 전이 유스케이스로 보낸다")
    void changeStatus_delegatesOtherStatusesToTransition() {
        for (String status : new String[] {"PENDING", "CONFIRMED", "PREPARING", "COMPLETED"}) {
            OrderStatusChangeCommand command = new OrderStatusChangeCommand(100L, status);

            service.changeStatus(command);

            verify(transitionUseCase).changeStatus(command);
        }
        verifyNoInteractions(cancelUseCase);
    }

    @Test
    @DisplayName("알 수 없는 상태 문자열: ORDER_STATUS_UNKNOWN으로 거절하고 어느 유스케이스도 부르지 않는다")
    void changeStatus_rejectsUnknownStatus() {
        assertThatThrownBy(() -> service.changeStatus(new OrderStatusChangeCommand(100L, "UNKNOWN")))
            .isInstanceOf(DomainException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.ORDER_STATUS_UNKNOWN);

        verifyNoInteractions(transitionUseCase, cancelUseCase);
    }

    @Test
    @DisplayName("트랜잭션 경계: 조립 서비스는 @Transactional이 없어 결제 취소의 PG 왕복을 트랜잭션 안으로 끌어들이지 않는다")
    void hasNoTransactionalAnnotation() {
        assertThat(OrderManagementStatusChangeService.class.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(Arrays.stream(OrderManagementStatusChangeService.class.getDeclaredMethods())
            .noneMatch(method -> method.isAnnotationPresent(Transactional.class))).isTrue();
    }
}
