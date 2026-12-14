package com.tastyhouse.application.order.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderDeliveryDestination;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.order.vo.OrderSchedule;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentMethod;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.domain.payment.model.PgProvider;
import com.tastyhouse.domain.payment.vo.Amount;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.coupon.service.CouponIssueService;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentSavePort;
import com.tastyhouse.application.point.service.PointLedgerService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AbandonedOrderCancelServiceTest {

    private static final OrderId ORDER_ID = OrderId.of(100L);
    private static final MemberId MEMBER_ID = MemberId.of(7L);
    private static final MemberCouponId MEMBER_COUPON_ID = MemberCouponId.of(31L);
    private static final String REFUND_REASON = "미결제 주문 자동 취소 환불";

    private final PaymentLoadPort paymentLoadPort = mock(PaymentLoadPort.class);
    private final PaymentSavePort paymentSavePort = mock(PaymentSavePort.class);
    private final OrderLoadPort orderLoadPort = mock(OrderLoadPort.class);
    private final OrderTransitionService orderTransitionService = mock(OrderTransitionService.class);
    private final PointLedgerService pointLedgerService = mock(PointLedgerService.class);
    private final CouponIssueService couponIssueService = mock(CouponIssueService.class);

    private final AbandonedOrderCancelService service = new AbandonedOrderCancelService(
        paymentLoadPort, paymentSavePort, orderLoadPort, orderTransitionService, pointLedgerService, couponIssueService
    );

    @Test
    @DisplayName("결제가 없으면 주문을 취소하고 쿠폰 복원·포인트 환급을 한다")
    void cancelsOrderWithoutPayment() {
        Order order = order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID);
        given(Optional.empty(), order);

        boolean cancelled = service.cancelAbandonedOrder(ORDER_ID.value());

        assertThat(cancelled).isTrue();
        verify(orderTransitionService).cancel(order);
        verify(pointLedgerService).refundPoints(MEMBER_ID, 500, REFUND_REASON);
        verify(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
        verifyNoInteractions(paymentSavePort);
    }

    @Test
    @DisplayName("승인 시도 없는 온라인 대기 결제는 FAILED로 바꾸고 주문 취소·혜택 반환을 한다")
    void failsPendingPaymentAndCancelsOrder() {
        Payment payment = payment(PaymentMethod.CREDIT_CARD, PaymentStatus.PENDING, null);
        Order order = order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID);
        given(Optional.of(payment), order);

        boolean cancelled = service.cancelAbandonedOrder(ORDER_ID.value());

        assertThat(cancelled).isTrue();
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(paymentSavePort).save(payment);
        verify(orderTransitionService).cancel(order);
        verify(pointLedgerService).refundPoints(MEMBER_ID, 500, REFUND_REASON);
        verify(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
    }

    @Test
    @DisplayName("실패 결제는 그대로 두고 주문 취소·혜택 반환을 한다")
    void keepsFailedPaymentAndCancelsOrder() {
        Payment payment = payment(PaymentMethod.KAKAO_PAY, PaymentStatus.FAILED, PgProvider.TOSS);
        Order order = order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID);
        given(Optional.of(payment), order);

        boolean cancelled = service.cancelAbandonedOrder(ORDER_ID.value());

        assertThat(cancelled).isTrue();
        assertThat(payment.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
        verifyNoInteractions(paymentSavePort);
        verify(orderTransitionService).cancel(order);
        verify(pointLedgerService).refundPoints(MEMBER_ID, 500, REFUND_REASON);
        verify(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
    }

    @Test
    @DisplayName("혜택 반환은 쿠폰을 먼저 복원한 뒤 포인트를 환급한다(주문 생성과 같은 쿠폰 → 포인트 잠금 순서)")
    void restoresCouponBeforeRefundingPoints() {
        given(Optional.empty(), order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID));

        service.cancelAbandonedOrder(ORDER_ID.value());

        InOrder ordered = inOrder(couponIssueService, pointLedgerService);
        ordered.verify(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
        ordered.verify(pointLedgerService).refundPoints(MEMBER_ID, 500, REFUND_REASON);
    }

    @Test
    @DisplayName("결제를 먼저 잠근 뒤 주문을 잠근다")
    void locksPaymentBeforeOrder() {
        given(Optional.empty(), order(OrderStatus.PENDING, 0, null));

        service.cancelAbandonedOrder(ORDER_ID.value());

        InOrder ordered = inOrder(paymentLoadPort, orderLoadPort);
        ordered.verify(paymentLoadPort).findByOrderIdForUpdate(ORDER_ID);
        ordered.verify(orderLoadPort).findByIdIncludingDeletedForUpdate(ORDER_ID);
    }

    @Test
    @DisplayName("재판정 때 승인 시도 표시가 생겼으면 건너뛴다")
    void skipsWhenPgAttemptAppeared() {
        given(Optional.of(payment(PaymentMethod.CREDIT_CARD, PaymentStatus.PENDING, PgProvider.TOSS)),
            order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID));

        assertSkipped();
    }

    @Test
    @DisplayName("재판정 때 주문 상태가 PENDING이 아니면 건너뛴다")
    void skipsWhenOrderNoLongerPending() {
        given(Optional.empty(), order(OrderStatus.CONFIRMED, 500, MEMBER_COUPON_ID));

        assertSkipped();
    }

    @Test
    @DisplayName("재판정 때 결제가 완료로 바뀌었으면 건너뛴다")
    void skipsWhenPaymentCompleted() {
        given(Optional.of(payment(PaymentMethod.CREDIT_CARD, PaymentStatus.COMPLETED, PgProvider.TOSS)),
            order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID));

        assertSkipped();
    }

    @Test
    @DisplayName("현장결제 대기 주문은 건너뛴다")
    void skipsOnSitePendingPayment() {
        given(Optional.of(payment(PaymentMethod.CASH_ON_SITE, PaymentStatus.PENDING, null)),
            order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID));

        assertSkipped();
    }

    @Test
    @DisplayName("주문이 사라졌으면 건너뛴다")
    void skipsWhenOrderMissing() {
        when(paymentLoadPort.findByOrderIdForUpdate(ORDER_ID)).thenReturn(Optional.empty());
        when(orderLoadPort.findByIdIncludingDeletedForUpdate(ORDER_ID)).thenReturn(Optional.empty());

        assertSkipped();
    }

    @Test
    @DisplayName("사용 포인트가 0이고 쿠폰이 없으면 반환 메서드를 호출하지 않는다")
    void skipsBenefitReturnWhenNothingUsed() {
        given(Optional.empty(), order(OrderStatus.PENDING, 0, null));

        service.cancelAbandonedOrder(ORDER_ID.value());

        verify(orderTransitionService).cancel(any(Order.class));
        verifyNoInteractions(pointLedgerService, couponIssueService);
    }

    @Test
    @DisplayName("사용 포인트가 null이면 0으로 보고 환급하지 않는다")
    void treatsNullUsedPointAsZero() {
        given(Optional.empty(), order(OrderStatus.PENDING, null, null));

        service.cancelAbandonedOrder(ORDER_ID.value());

        verifyNoInteractions(pointLedgerService);
    }

    @Test
    @DisplayName("혜택 반환 중 예외가 나면 삼키지 않고 밖으로 전파한다")
    void propagatesBenefitReturnFailure() {
        given(Optional.empty(), order(OrderStatus.PENDING, 500, MEMBER_COUPON_ID));
        doThrow(new IllegalStateException("쿠폰 저장 실패")).when(couponIssueService).restoreCoupon(MEMBER_COUPON_ID);

        assertThatThrownBy(() -> service.cancelAbandonedOrder(ORDER_ID.value()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("쿠폰 저장 실패");
    }

    @Test
    @DisplayName("포인트 환급 중 예외가 나면 삼키지 않고 전파한다")
    void propagatesPointRefundFailure() {
        given(Optional.empty(), order(OrderStatus.PENDING, 500, null));
        doThrow(new IllegalStateException("포인트 환급 실패"))
            .when(pointLedgerService).refundPoints(any(MemberId.class), anyInt(), anyString());

        assertThatThrownBy(() -> service.cancelAbandonedOrder(ORDER_ID.value()))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("포인트 환급 실패");
        verifyNoInteractions(couponIssueService);
    }

    private void assertSkipped() {
        boolean cancelled = service.cancelAbandonedOrder(ORDER_ID.value());

        assertThat(cancelled).isFalse();
        verify(orderTransitionService, never()).cancel(any(Order.class));
        verify(pointLedgerService, never()).refundPoints(any(MemberId.class), anyInt(), anyString());
        verifyNoInteractions(couponIssueService, paymentSavePort);
    }

    private void given(Optional<Payment> payment, Order order) {
        when(paymentLoadPort.findByOrderIdForUpdate(ORDER_ID)).thenReturn(payment);
        when(orderLoadPort.findByIdIncludingDeletedForUpdate(ORDER_ID)).thenReturn(Optional.of(order));
    }

    private static Order order(OrderStatus orderStatus, Integer usedPoint, MemberCouponId memberCouponId) {
        return Order.reconstitute(
            ORDER_ID.value(), MEMBER_ID, ShopId.of(1L), "ORD-1", null, orderStatus,
            "주문자", "01012345678", "orderer@tastyhouse.com",
            21000, 0, 0, 0, 0, 0, 0, 21000, OrderDeliveryDestination.none(), OrderSchedule.none(),
            memberCouponId, usedPoint, 0,
            false, LocalDateTime.of(2026, 12, 14, 8, 0), LocalDateTime.of(2026, 12, 14, 8, 0)
        );
    }

    private static Payment payment(PaymentMethod paymentMethod, PaymentStatus paymentStatus, PgProvider pgProvider) {
        return Payment.reconstitute(
            200L, ORDER_ID, paymentMethod, paymentStatus, new Amount(21000),
            pgProvider, null, "pg-order-1", null, null, null, null, null, null, null,
            LocalDateTime.of(2026, 12, 14, 8, 0)
        );
    }
}
