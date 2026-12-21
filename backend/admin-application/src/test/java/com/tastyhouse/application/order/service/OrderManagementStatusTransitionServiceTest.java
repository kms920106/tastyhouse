package com.tastyhouse.application.order.service;

import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.application.order.port.in.OrderStatusChangeCommand;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OrderManagementStatusTransitionServiceTest {

    private static final long ORDER_ID = 100L;

    private final OrderTransitionService orderTransitionService = mock(OrderTransitionService.class);
    private final PaymentLoadPort paymentLoadPort = mock(PaymentLoadPort.class);
    private final OrderManagementStatusTransitionService service =
        new OrderManagementStatusTransitionService(orderTransitionService, paymentLoadPort);
    private final Order order = mock(Order.class);

    @Test
    @DisplayName("주문 확인 요청: 결제 행이 없으면 ORDER_CONFIRM_PAYMENT_NOT_COMPLETED로 거절하고 상태를 바꾸지 않는다")
    void confirm_rejectsWhenPaymentMissing() {
        given(paymentLoadPort.findByOrderIdForUpdate(OrderId.of(ORDER_ID))).willReturn(Optional.empty());
        given(orderTransitionService.loadForUpdate(OrderId.of(ORDER_ID))).willReturn(order);

        assertRejected();
    }

    @Test
    @DisplayName("주문 확인 요청: 결제가 대기 중이면 ORDER_CONFIRM_PAYMENT_NOT_COMPLETED로 거절하고 상태를 바꾸지 않는다")
    void confirm_rejectsWhenPaymentPending() {
        givenPayment(PaymentStatus.PENDING);

        assertRejected();
    }

    @Test
    @DisplayName("주문 확인 요청: 결제가 실패했으면 ORDER_CONFIRM_PAYMENT_NOT_COMPLETED로 거절하고 상태를 바꾸지 않는다")
    void confirm_rejectsWhenPaymentFailed() {
        givenPayment(PaymentStatus.FAILED);

        assertRejected();
    }

    @Test
    @DisplayName("주문 확인 요청: 주문이 없으면 결제 판정보다 먼저 ORDER_NOT_FOUND로 거절하고 상태를 바꾸지 않는다")
    void confirm_rejectsMissingOrderBeforePaymentCheck() {
        given(paymentLoadPort.findByOrderIdForUpdate(OrderId.of(ORDER_ID))).willReturn(Optional.empty());
        given(orderTransitionService.loadForUpdate(OrderId.of(ORDER_ID)))
            .willThrow(new ResourceNotFoundException(ApplicationErrorCode.ORDER_NOT_FOUND));

        assertThatThrownBy(() -> service.changeStatus(new OrderStatusChangeCommand(ORDER_ID, "CONFIRMED")))
            .isInstanceOf(ResourceNotFoundException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.ORDER_NOT_FOUND);

        verify(orderTransitionService, never()).changeStatus(any(Order.class), any());
    }

    @Test
    @DisplayName("주문 확인 요청: 결제가 취소됐으면 전이 검사보다 먼저 ORDER_CONFIRM_PAYMENT_NOT_COMPLETED로 거절한다")
    void confirm_rejectsWhenPaymentCancelled() {
        givenPayment(PaymentStatus.CANCELLED);

        assertRejected();
    }

    @Test
    @DisplayName("주문 확인 요청: 결제가 완료됐으면 결제를 먼저 잠그고 주문을 잠근 뒤 CONFIRMED로 바꾼다")
    void confirm_changesStatusWhenPaymentCompleted() {
        givenPayment(PaymentStatus.COMPLETED);

        service.changeStatus(new OrderStatusChangeCommand(ORDER_ID, "CONFIRMED"));

        InOrder lockOrder = inOrder(paymentLoadPort, orderTransitionService);
        lockOrder.verify(paymentLoadPort).findByOrderIdForUpdate(OrderId.of(ORDER_ID));
        lockOrder.verify(orderTransitionService).loadForUpdate(OrderId.of(ORDER_ID));
        lockOrder.verify(orderTransitionService).changeStatus(order, OrderStatus.CONFIRMED);
    }

    @Test
    @DisplayName("주문 확인 외 요청: PREPARING은 결제 포트를 부르지 않고 기존처럼 상태만 바꾼다")
    void preparing_skipsPaymentCheck() {
        service.changeStatus(new OrderStatusChangeCommand(ORDER_ID, "PREPARING"));

        verify(orderTransitionService).changeStatus(OrderId.of(ORDER_ID), OrderStatus.PREPARING);
        verifyNoInteractions(paymentLoadPort);
    }

    private void givenPayment(PaymentStatus status) {
        Payment payment = mock(Payment.class);
        given(payment.getPaymentStatus()).willReturn(status);
        given(paymentLoadPort.findByOrderIdForUpdate(OrderId.of(ORDER_ID))).willReturn(Optional.of(payment));
        given(orderTransitionService.loadForUpdate(OrderId.of(ORDER_ID))).willReturn(order);
    }

    private void assertRejected() {
        assertThatThrownBy(() -> service.changeStatus(new OrderStatusChangeCommand(ORDER_ID, "CONFIRMED")))
            .isInstanceOf(ApplicationException.class)
            .extracting("errorCode")
            .isEqualTo(AdminErrorCode.ORDER_CONFIRM_PAYMENT_NOT_COMPLETED);

        verify(orderTransitionService, never()).changeStatus(any(Order.class), any());
        verify(orderTransitionService, never()).changeStatus(any(OrderId.class), any());
    }
}
