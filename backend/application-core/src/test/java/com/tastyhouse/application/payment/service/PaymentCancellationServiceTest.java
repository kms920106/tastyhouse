package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderDeliveryDestination;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.order.vo.OrderSchedule;
import com.tastyhouse.domain.payment.event.PaymentCancelledEvent;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.domain.payment.model.PaymentCancellationTarget;
import com.tastyhouse.domain.payment.model.PaymentMethod;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.domain.payment.model.PgProvider;
import com.tastyhouse.domain.payment.vo.Amount;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.coupon.service.CouponIssueService;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;
import com.tastyhouse.application.order.port.out.write.OrderSavePort;
import com.tastyhouse.application.order.service.OrderTransitionService;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentSavePort;
import com.tastyhouse.application.point.service.PointLedgerService;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class PaymentCancellationServiceTest {

    private static final MemberId MEMBER_ID = MemberId.of(7L);
    private static final MemberId OTHER_MEMBER_ID = MemberId.of(99L);
    private static final OrderId ORDER_ID = OrderId.of(100L);
    private static final PaymentId PAYMENT_ID = PaymentId.of(200L);
    private static final MemberCouponId MEMBER_COUPON_ID = MemberCouponId.of(300L);
    private static final PaymentCancellationActor MEMBER = PaymentCancellationActor.member(MEMBER_ID);
    private static final PaymentCancellationActor OTHER_MEMBER = PaymentCancellationActor.member(OTHER_MEMBER_ID);
    private static final PaymentCancellationActor ADMIN = PaymentCancellationActor.admin();

    @Test
    @DisplayName("반영: 결제와 주문을 함께 취소 저장하고 포인트 원복 이벤트를 발행한다")
    void applyCancellation_cancelsPaymentAndOrderTogether() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        PaymentCancelCode code = fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", true);

        assertThat(code).isEqualTo(PaymentCancelCode.SUCCESS);
        assertThat(fixture.paymentPersistence.lastSaved.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(fixture.paymentPersistence.lastSaved.getCancelReason()).isEqualTo("고객 변심");
        assertThat(fixture.orderPersistence.lastSaved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);

        PaymentCancelledEvent event = (PaymentCancelledEvent) fixture.eventPublisher.published.getFirst();
        assertThat(event.usedPoint()).isEqualTo(500);
        assertThat(event.earnedPoint()).isEqualTo(300);
        assertThat(event.memberCouponId()).isEqualTo(MEMBER_COUPON_ID);
        assertThat(event.cancelReason()).isEqualTo("고객 변심");
    }

    @Test
    @DisplayName("반영: 이벤트 발행 전에 주문 값 스냅샷으로 CANCELLATION 정산 행을 PENDING으로 등록한다")
    void applyCancellation_registersCancellationSettlementFromOrderSnapshot() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", true);

        ArgumentCaptor<PaymentBenefitSettlement> registered = ArgumentCaptor.forClass(PaymentBenefitSettlement.class);
        verify(fixture.settlementService).register(registered.capture());
        PaymentBenefitSettlement settlement = registered.getValue();
        assertThat(settlement.getPaymentId()).isEqualTo(PAYMENT_ID);
        assertThat(settlement.getSettlementType()).isEqualTo(PaymentBenefitSettlementType.CANCELLATION);
        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.PENDING);
        assertThat(settlement.getMemberId()).isEqualTo(MEMBER_ID);
        assertThat(settlement.getMemberCouponId()).isEqualTo(MEMBER_COUPON_ID);
        assertThat(settlement.getUsedPoint()).isEqualTo(500);
        assertThat(settlement.getEarnedPoint()).isEqualTo(300);
        assertThat(fixture.eventPublisher.published).hasSize(1);
    }

    @Test
    @DisplayName("사전 판정: 완료된 토스 결제는 PG 취소가 필요하다고 알리고 pgTid·pgOrderId를 함께 돌려준다")
    void prepareCancellation_requiresPgCancelForCompletedTossPayment() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        PaymentCancellationTarget target = fixture.service.prepareCancellation(MEMBER, PAYMENT_ID);

        assertThat(target.isRejected()).isFalse();
        assertThat(target.pgCancelRequired()).isTrue();
        assertThat(target.pgProvider()).isEqualTo(PgProvider.TOSS);
        assertThat(target.pgTid()).isEqualTo("tid-1");
        assertThat(target.pgOrderId()).isEqualTo("pg-order-1");
    }

    @Test
    @DisplayName("결제 상태 확인: 결제가 취소 상태면 true, 완료 상태면 false다")
    void isPaymentCancelled_reflectsPaymentStatus() {
        assertThat(Fixture.with(PaymentStatus.CANCELLED, OrderStatus.CANCELLED).service
            .isPaymentCancelled(PAYMENT_ID)).isTrue();
        assertThat(Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CANCELLED).service
            .isPaymentCancelled(PAYMENT_ID)).isFalse();
    }

    @Test
    @DisplayName("사전 판정: 토스 외 PG로 완료된 결제도 PG 취소 대상으로 판정하고 담당 PG를 함께 돌려준다")
    void prepareCancellation_carriesProviderForNonTossPayment() {
        Fixture fixture = Fixture.with(PgProvider.KAKAO, PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        PaymentCancellationTarget target = fixture.service.prepareCancellation(MEMBER, PAYMENT_ID);

        assertThat(target.isRejected()).isFalse();
        assertThat(target.pgCancelRequired()).isTrue();
        assertThat(target.pgProvider()).isEqualTo(PgProvider.KAKAO);
    }

    @Test
    @DisplayName("사전 판정: 아직 승인되지 않은 결제는 PG 취소가 필요하지 않다")
    void prepareCancellation_skipsPgCancelForPendingPayment() {
        Fixture fixture = Fixture.with(PaymentStatus.PENDING, OrderStatus.PENDING);

        PaymentCancellationTarget target = fixture.service.prepareCancellation(MEMBER, PAYMENT_ID);

        assertThat(target.isRejected()).isFalse();
        assertThat(target.pgCancelRequired()).isFalse();
    }

    @Test
    @DisplayName("사전 판정: 판정만 하므로 결제·주문을 저장하지 않는다(PG 호출 전이라 상태를 바꿀 수 없다)")
    void prepareCancellation_doesNotMutateState() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        fixture.service.prepareCancellation(MEMBER, PAYMENT_ID);

        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        assertThat(fixture.orderPersistence.lastSaved).isNull();
        assertThat(fixture.eventPublisher.published).isEmpty();
    }

    @Test
    @DisplayName("사전 판정 거절: 조리가 시작된 주문은 거절 코드만 돌려주고 결제·주문 모두 바꾸지 않는다")
    void prepareCancellation_rejectsWhenPreparing() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.PREPARING);

        PaymentCancellationTarget target = fixture.service.prepareCancellation(MEMBER, PAYMENT_ID);

        assertThat(target.isRejected()).isTrue();
        assertThat(target.rejectCode()).isEqualTo(PaymentCancelCode.ALREADY_PREPARING);
        assertThat(target.pgCancelRequired()).isFalse();
        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        assertThat(fixture.orderPersistence.lastSaved).isNull();
        assertThat(fixture.eventPublisher.published).isEmpty();
    }

    @Test
    @DisplayName("사전 판정 거절: 이미 취소·완료된 주문은 각각의 코드를 돌려준다")
    void prepareCancellation_rejectsWhenAlreadyCancelledOrCompleted() {
        assertThat(Fixture.with(PaymentStatus.CANCELLED, OrderStatus.CANCELLED).service
            .prepareCancellation(MEMBER, PAYMENT_ID).rejectCode()).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertThat(Fixture.with(PaymentStatus.COMPLETED, OrderStatus.COMPLETED).service
            .prepareCancellation(MEMBER, PAYMENT_ID).rejectCode()).isEqualTo(PaymentCancelCode.ORDER_COMPLETED);
    }

    @Test
    @DisplayName("반영 재판정: PG 취소 후 주문이 조리 시작으로 넘어갔으면 상태를 바꾸지 않고 거절 코드를 돌려준다")
    void applyCancellation_rejectsWhenOrderMovedDuringPgRoundTrip() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.PREPARING);

        PaymentCancelCode code = fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", true);

        assertThat(code).isEqualTo(PaymentCancelCode.ALREADY_PREPARING);
        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        assertThat(fixture.orderPersistence.lastSaved).isNull();
        assertThat(fixture.eventPublisher.published).isEmpty();
        verify(fixture.settlementService, never()).register(any());
    }

    @Test
    @DisplayName("반영 거절: PG 시도가 기록된 대기 결제는 결과가 확정될 때까지 PAYMENT_CANCEL_UNCONFIRMED(409)로 거절하고 아무것도 바꾸지 않는다")
    void applyCancellation_rejectsPendingPaymentWithPgAttempt() {
        Fixture fixture = Fixture.with(PgProvider.TOSS, PaymentStatus.PENDING, OrderStatus.PENDING);

        assertThatThrownBy(() -> fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", false))
            .isInstanceOf(BusinessException.class)
            .satisfies(e -> assertThat(((BusinessException) e).getErrorCode()).isEqualTo(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED));

        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        assertThat(fixture.orderPersistence.lastSaved).isNull();
        assertThat(fixture.eventPublisher.published).isEmpty();
        verify(fixture.settlementService, never()).register(any());
    }

    @Test
    @DisplayName("반영 거절: 사전 판정은 대기 결제라 PG 취소 없이 진행했는데 그사이 승인이 끝나 완료 결제가 됐으면 환불 없이 취소하지 않고 PAYMENT_CANCEL_UNCONFIRMED(409)로 거절한다")
    void applyCancellation_rejectsWhenPaymentCompletedAfterPrepare() {
        Fixture fixture = Fixture.with(PgProvider.TOSS, PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        assertThatThrownBy(() -> fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", false))
            .isInstanceOf(BusinessException.class)
            .satisfies(e -> assertThat(((BusinessException) e).getErrorCode()).isEqualTo(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED));

        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        assertThat(fixture.orderPersistence.lastSaved).isNull();
        assertThat(fixture.eventPublisher.published).isEmpty();
        verify(fixture.settlementService, never()).register(any());
    }

    @Test
    @DisplayName("반영: PG를 거치지 않은 현장결제 완료 결제는 사전 판정이 PG 취소 불필요여도 기존처럼 취소한다")
    void applyCancellation_cancelsCompletedOnSitePaymentWithoutPgCancel() {
        Fixture fixture = Fixture.with(null, PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        PaymentCancelCode code = fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", false);

        assertThat(code).isEqualTo(PaymentCancelCode.SUCCESS);
        assertThat(fixture.paymentPersistence.lastSaved.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(fixture.orderPersistence.lastSaved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    @DisplayName("반영: PG 시도가 없는 대기 결제(결제창을 닫고 떠난 경우)는 기존처럼 취소한다")
    void applyCancellation_cancelsPendingPaymentWithoutPgAttempt() {
        Fixture fixture = Fixture.with(null, PaymentStatus.PENDING, OrderStatus.PENDING);

        PaymentCancelCode code = fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", false);

        assertThat(code).isEqualTo(PaymentCancelCode.SUCCESS);
        assertThat(fixture.paymentPersistence.lastSaved.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(fixture.orderPersistence.lastSaved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
    }

    @Test
    @DisplayName("거절: 다른 회원의 주문이면 사전 판정·반영 모두 PAYMENT_ACCESS_DENIED로 거절한다")
    void cancel_rejectsOtherMember() {
        Fixture prepareFixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);
        assertThatThrownBy(() -> prepareFixture.service.prepareCancellation(OTHER_MEMBER, PAYMENT_ID))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining(ApplicationErrorCode.PAYMENT_ACCESS_DENIED.getDefaultMessage());

        Fixture applyFixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);
        assertThatThrownBy(() -> applyFixture.service.applyCancellation(OTHER_MEMBER, PAYMENT_ID, "사유", true))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining(ApplicationErrorCode.PAYMENT_ACCESS_DENIED.getDefaultMessage());

        assertThat(applyFixture.paymentPersistence.lastSaved).isNull();
        assertThat(applyFixture.orderPersistence.lastSaved).isNull();
    }

    @Test
    @DisplayName("취소 반영: 결제 행을 트랜잭션 첫 조회에서 잠금 조회로 읽고, 그 뒤 주문도 잠금 조회로 읽는다")
    void applyCancellation_loadsPaymentWithLock() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", true);

        assertThat(fixture.orderPersistence.lockedLoadsAtFirstOrderLoad).isEqualTo(1);
        assertThat(fixture.paymentPersistence.lockedLoads).isEqualTo(1);
        assertThat(fixture.paymentPersistence.plainLoads).isZero();
        assertThat(fixture.orderPersistence.lockedLoads).isEqualTo(1);
        assertThat(fixture.orderPersistence.plainLoads).isZero();
    }

    @Test
    @DisplayName("취소 준비: PG 왕복 전 사전 확인은 결제·주문 행을 잠그지 않는다")
    void prepareCancellation_doesNotLockPayment() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        fixture.service.prepareCancellation(MEMBER, PAYMENT_ID);

        assertThat(fixture.paymentPersistence.lockedLoads).isZero();
        assertThat(fixture.paymentPersistence.plainLoads).isEqualTo(1);
        assertThat(fixture.orderPersistence.lockedLoads).isZero();
    }

    @Test
    @DisplayName("관리자 행위자: 소유권 검사 없이 다른 회원의 주문도 취소하고 이벤트의 회원은 주문자다")
    void applyCancellation_adminCancelsOtherMembersOrderWithoutOwnershipCheck() {
        Fixture fixture = Fixture.withOrderOf(OTHER_MEMBER_ID, PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        PaymentCancellationTarget target = fixture.service.prepareCancellation(ADMIN, PAYMENT_ID);
        PaymentCancelCode code = fixture.service.applyCancellation(ADMIN, PAYMENT_ID, "관리자 주문 취소", true);

        assertThat(target.isRejected()).isFalse();
        assertThat(code).isEqualTo(PaymentCancelCode.SUCCESS);
        assertThat(fixture.paymentPersistence.lastSaved.getPaymentStatus()).isEqualTo(PaymentStatus.CANCELLED);
        assertThat(fixture.orderPersistence.lastSaved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        PaymentCancelledEvent event = (PaymentCancelledEvent) fixture.eventPublisher.published.getFirst();
        assertThat(event.memberId()).isEqualTo(OTHER_MEMBER_ID);
    }

    @Test
    @DisplayName("회원 행위자: 취소 이벤트의 회원은 주문자이며 요청 회원과 같다")
    void applyCancellation_memberEventCarriesOrderMember() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        fixture.service.applyCancellation(MEMBER, PAYMENT_ID, "고객 변심", true);

        PaymentCancelledEvent event = (PaymentCancelledEvent) fixture.eventPublisher.published.getFirst();
        assertThat(event.memberId()).isEqualTo(MEMBER_ID);
    }

    @Test
    @DisplayName("관리자 사전 판정: 결제가 없으면 미결제 분기(paymentId 없음)로 판정하고 잠그지 않는다")
    void prepareByOrder_returnsUnpaidWhenNoPayment() {
        Fixture fixture = Fixture.unpaid(OrderStatus.CONFIRMED);

        AdminCancellationPlan plan = fixture.service.prepareByOrder(ORDER_ID);

        assertThat(plan.isUnpaid()).isTrue();
        assertThat(fixture.paymentPersistence.lockedLoads).isZero();
        assertThat(fixture.orderPersistence.lockedLoads).isZero();
    }

    @Test
    @DisplayName("관리자 사전 판정: 실패한 결제는 미결제 분기로, 그 밖의 결제는 결제 취소 분기로 판정한다")
    void prepareByOrder_branchesByPaymentStatus() {
        assertThat(Fixture.with(PaymentStatus.FAILED, OrderStatus.PENDING).service
            .prepareByOrder(ORDER_ID).isUnpaid()).isTrue();
        assertThat(Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED).service
            .prepareByOrder(ORDER_ID).paymentId()).isEqualTo(PAYMENT_ID);
        assertThat(Fixture.with(PaymentStatus.PENDING, OrderStatus.PENDING).service
            .prepareByOrder(ORDER_ID).paymentId()).isEqualTo(PAYMENT_ID);
    }

    @Test
    @DisplayName("관리자 사전 판정: 준비 중·완료·취소된 주문은 기존과 같은 ORDER_ALREADY_* 도메인 에러로 거절한다")
    void prepareByOrder_rejectsNonCancellableOrder() {
        assertThatThrownBy(() -> Fixture.with(PaymentStatus.COMPLETED, OrderStatus.PREPARING).service.prepareByOrder(ORDER_ID))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.ORDER_ALREADY_PREPARING);
        assertThatThrownBy(() -> Fixture.with(PaymentStatus.COMPLETED, OrderStatus.COMPLETED).service.prepareByOrder(ORDER_ID))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.ORDER_ALREADY_COMPLETED);
        assertThatThrownBy(() -> Fixture.with(PaymentStatus.CANCELLED, OrderStatus.CANCELLED).service.prepareByOrder(ORDER_ID))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.ORDER_ALREADY_CANCELLED);
    }

    @Test
    @DisplayName("미결제 취소: 결제 행을 먼저 잠그고 주문을 잠근 뒤 주문을 취소하고 쿠폰 복원 → 포인트 환급 순으로 돌려준다")
    void cancelUnpaid_cancelsOrderAndReturnsBenefitsInOrder() {
        Fixture fixture = Fixture.unpaid(OrderStatus.CONFIRMED);

        PaymentCancelCode code = fixture.service.cancelUnpaid(ORDER_ID);

        assertThat(code).isEqualTo(PaymentCancelCode.SUCCESS);
        assertThat(fixture.orderPersistence.lockedLoadsAtFirstOrderLoad).isEqualTo(1);
        assertThat(fixture.orderPersistence.lockedLoads).isEqualTo(1);
        assertThat(fixture.orderPersistence.plainLoads).isZero();
        assertThat(fixture.orderPersistence.lastSaved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        assertThat(fixture.eventPublisher.published).isEmpty();

        InOrder order = inOrder(fixture.couponIssueService, fixture.pointLedgerService);
        order.verify(fixture.couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
        order.verify(fixture.pointLedgerService).refundPoints(MEMBER_ID, 500, "관리자 주문 취소 환불");
        verifyNoInteractions(fixture.settlementService);
    }

    @Test
    @DisplayName("미결제 취소: 실패한 결제만 있는 주문도 결제 행은 건드리지 않고 주문 취소·혜택 반환을 한다")
    void cancelUnpaid_acceptsFailedPayment() {
        Fixture fixture = Fixture.with(PaymentStatus.FAILED, OrderStatus.PENDING);

        PaymentCancelCode code = fixture.service.cancelUnpaid(ORDER_ID);

        assertThat(code).isEqualTo(PaymentCancelCode.SUCCESS);
        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        assertThat(fixture.orderPersistence.lastSaved.getOrderStatus()).isEqualTo(OrderStatus.CANCELLED);
        verify(fixture.couponIssueService).restoreCoupon(MEMBER_COUPON_ID);
    }

    @Test
    @DisplayName("미결제 취소 재판정: 사전 판정 뒤 결제가 생겼으면 PAYMENT_CANCEL_UNCONFIRMED(409)로 거절하고 아무것도 바꾸지 않는다")
    void cancelUnpaid_rejectsWhenPaymentAppeared() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        assertThatThrownBy(() -> fixture.service.cancelUnpaid(ORDER_ID))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);

        assertThat(fixture.orderPersistence.lastSaved).isNull();
        verifyNoInteractions(fixture.couponIssueService, fixture.pointLedgerService);
    }

    @Test
    @DisplayName("미결제 취소 재판정: 잠금 조회 시점에 이미 준비 중·취소·완료된 주문은 거절 코드를 돌려주고 주문·혜택을 바꾸지 않는다")
    void cancelUnpaid_returnsRejectCodeWhenOrderMovedBeforeLock() {
        Map<OrderStatus, PaymentCancelCode> expected = Map.of(
            OrderStatus.PREPARING, PaymentCancelCode.ALREADY_PREPARING,
            OrderStatus.CANCELLED, PaymentCancelCode.ALREADY_CANCELLED,
            OrderStatus.COMPLETED, PaymentCancelCode.ORDER_COMPLETED
        );

        expected.forEach((orderStatus, cancelCode) -> {
            Fixture fixture = Fixture.unpaid(orderStatus);

            PaymentCancelCode code = fixture.service.cancelUnpaid(ORDER_ID);

            assertThat(code).isEqualTo(cancelCode);
            assertThat(fixture.orderPersistence.lastSaved).isNull();
            verifyNoInteractions(fixture.couponIssueService, fixture.pointLedgerService);
        });
    }

    @Test
    @DisplayName("미결제 취소 재판정: 잠금 시점에 주문이 이미 취소됐으면 결제가 생겼더라도 상태 거절 코드(ALREADY_CANCELLED)를 먼저 돌려주고 아무것도 바꾸지 않는다")
    void cancelUnpaid_returnsRejectCodeBeforePaymentCheck() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CANCELLED);

        PaymentCancelCode code = fixture.service.cancelUnpaid(ORDER_ID);

        assertThat(code).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertThat(fixture.orderPersistence.lastSaved).isNull();
        assertThat(fixture.paymentPersistence.lastSaved).isNull();
        verifyNoInteractions(fixture.couponIssueService, fixture.pointLedgerService);
    }

    @Test
    @DisplayName("사전 판정: 취소 가능 대상에 결제 금액을 환불 가능 잔액으로 싣는다")
    void prepareCancellation_carriesPaymentAmountAsRefundableAmount() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);

        PaymentCancellationTarget target = fixture.service.prepareCancellation(MEMBER, PAYMENT_ID);

        assertThat(target.isRejected()).isFalse();
        assertThat(target.refundableAmount()).isEqualTo(21000);
    }

    @Test
    @DisplayName("선점: 리스 만료 시각을 지금 + 2분의 초 단위로 잘라 저장 포트에 넘기고, 성공하면 그 시각을 돌려준다")
    void claimCancellation_savesSecondTruncatedLeaseAndReturnsIt() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 12, 0, 0, 750_000_000);

        Optional<LocalDateTime> claimed = fixture.service.claimCancellation(PAYMENT_ID, now);

        LocalDateTime expected = LocalDateTime.of(2026, 12, 20, 12, 2, 0);
        assertThat(claimed).contains(expected);
        assertThat(fixture.paymentPersistence.claimAttempts).singleElement()
            .satisfies(args -> assertThat(args).containsExactly(now, expected));
    }

    @Test
    @DisplayName("선점: 저장 포트가 선점에 실패하면 빈 값을 돌려준다")
    void claimCancellation_returnsEmptyWhenAlreadyClaimed() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 12, 0, 0);
        fixture.service.claimCancellation(PAYMENT_ID, now);

        Optional<LocalDateTime> second = fixture.service.claimCancellation(PAYMENT_ID, now.plusSeconds(30));

        assertThat(second).isEmpty();
    }

    @Test
    @DisplayName("해제: 자기가 선점한 리스 시각으로 저장 포트의 해제를 위임해, 곧바로 다시 선점할 수 있다")
    void releaseCancellationClaim_delegatesToSavePort() {
        Fixture fixture = Fixture.with(PaymentStatus.COMPLETED, OrderStatus.CONFIRMED);
        LocalDateTime now = LocalDateTime.of(2026, 12, 20, 12, 0, 0);
        LocalDateTime claimedUntil = fixture.service.claimCancellation(PAYMENT_ID, now).orElseThrow();

        fixture.service.releaseCancellationClaim(PAYMENT_ID, claimedUntil);

        assertThat(fixture.paymentPersistence.cancelClaimedUntil).isNull();
        assertThat(fixture.service.claimCancellation(PAYMENT_ID, now.plusSeconds(1))).isPresent();
    }

    @Test
    @DisplayName("회원 행위자: 회원 식별자가 없으면 INVALID_INPUT으로 거절한다")
    void memberActor_rejectsNullMemberId() {
        assertThatThrownBy(() -> PaymentCancellationActor.member(null))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.INVALID_INPUT);
    }

    private static final class Fixture {

        private final PaymentCancellationService service;
        private final FakePaymentPersistence paymentPersistence;
        private final FakeOrderPersistence orderPersistence;
        private final DomainEventPublisherStub eventPublisher;
        private final CouponIssueService couponIssueService;
        private final PointLedgerService pointLedgerService;
        private final PaymentBenefitSettlementService settlementService;

        private Fixture(Payment payment, Order order) {
            this.paymentPersistence = new FakePaymentPersistence(payment);
            this.orderPersistence = new FakeOrderPersistence(order, paymentPersistence);
            this.eventPublisher = new DomainEventPublisherStub();
            this.couponIssueService = mock(CouponIssueService.class);
            this.pointLedgerService = mock(PointLedgerService.class);
            this.settlementService = mock(PaymentBenefitSettlementService.class);
            this.service = new PaymentCancellationService(
                paymentPersistence,
                paymentPersistence,
                new OrderTransitionService(orderPersistence, orderPersistence),
                couponIssueService,
                pointLedgerService,
                settlementService,
                eventPublisher
            );
        }

        private static Fixture with(PaymentStatus paymentStatus, OrderStatus orderStatus) {
            return with(PgProvider.TOSS, paymentStatus, orderStatus);
        }

        private static Fixture with(PgProvider pgProvider, PaymentStatus paymentStatus, OrderStatus orderStatus) {
            return new Fixture(payment(pgProvider, paymentStatus), order(orderStatus));
        }

        private static Fixture unpaid(OrderStatus orderStatus) {
            return new Fixture(null, order(MEMBER_ID, orderStatus));
        }

        private static Fixture withOrderOf(MemberId orderMemberId, PaymentStatus paymentStatus, OrderStatus orderStatus) {
            return new Fixture(payment(PgProvider.TOSS, paymentStatus), order(orderMemberId, orderStatus));
        }

        private static Payment payment(PgProvider pgProvider, PaymentStatus paymentStatus) {
            return Payment.reconstitute(
                PAYMENT_ID.value(), ORDER_ID, PaymentMethod.CREDIT_CARD, paymentStatus, new Amount(21000),
                pgProvider, "tid-1", "pg-order-1", null, null, null,
                LocalDateTime.of(2026, 7, 31, 9, 30), null, null, null,
                LocalDateTime.of(2026, 7, 31, 9, 0)
            );
        }

        private static Order order(OrderStatus orderStatus) {
            return order(MEMBER_ID, orderStatus);
        }

        private static Order order(MemberId orderMemberId, OrderStatus orderStatus) {
            return Order.reconstitute(
                ORDER_ID.value(), orderMemberId, ShopId.of(1L), "ORD-1", null, orderStatus,
                "주문자", "01012345678", "orderer@tastyhouse.com",
                21000, 0, 0, 500, 500, 0, 0, 21000, OrderDeliveryDestination.none(), OrderSchedule.none(), MEMBER_COUPON_ID, 500, 300,
                false, LocalDateTime.of(2026, 7, 31, 9, 0), LocalDateTime.of(2026, 7, 31, 9, 0)
            );
        }
    }

    private static final class FakePaymentPersistence implements PaymentLoadPort, PaymentSavePort {

        private final Payment stored;
        private Payment lastSaved;
        private int lockedLoads;
        private int plainLoads;
        private LocalDateTime cancelClaimedUntil;
        private final List<LocalDateTime[]> claimAttempts = new ArrayList<>();

        private FakePaymentPersistence(Payment stored) {
            this.stored = stored;
        }

        @Override
        public Optional<Payment> findById(PaymentId paymentId) {
            plainLoads++;
            return Optional.of(stored);
        }

        @Override
        public Optional<Payment> findByIdForUpdate(PaymentId paymentId) {
            lockedLoads++;
            return Optional.of(stored);
        }

        @Override
        public Optional<Payment> findByPgOrderId(String pgOrderId) {
            return Optional.of(stored);
        }

        @Override
        public Optional<Payment> findByPgOrderIdForUpdate(String pgOrderId) {
            return Optional.of(stored);
        }

        @Override
        public Optional<Payment> findByOrderId(OrderId orderId) {
            plainLoads++;
            return Optional.ofNullable(stored);
        }

        @Override
        public Optional<Payment> findByOrderIdForUpdate(OrderId orderId) {
            lockedLoads++;
            return Optional.ofNullable(stored);
        }

        @Override
        public boolean existsByOrderId(OrderId orderId) {
            return true;
        }

        @Override
        public List<Payment> findAllPgAttemptedReconcileDueByStatusCreatedBetween(
            PaymentStatus status, LocalDateTime from, LocalDateTime to, LocalDateTime dueAt, int limit
        ) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int findReconcileAttemptCount(PaymentId paymentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<String> findPgAttemptTokenForUpdate(PaymentId paymentId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void savePgAttemptToken(PaymentId paymentId, String token) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void expirePgAttemptTokenIfMatches(PaymentId paymentId, String token) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean saveCancelClaimIfFree(PaymentId paymentId, LocalDateTime now, LocalDateTime claimedUntil) {
            claimAttempts.add(new LocalDateTime[] {now, claimedUntil});
            if (cancelClaimedUntil != null && cancelClaimedUntil.isAfter(now)) {
                return false;
            }
            cancelClaimedUntil = claimedUntil;
            return true;
        }

        @Override
        public void expireCancelClaimIfMatches(PaymentId paymentId, LocalDateTime claimedUntil) {
            if (claimedUntil.equals(cancelClaimedUntil)) {
                cancelClaimedUntil = null;
            }
        }

        @Override
        public Payment save(Payment payment) {
            this.lastSaved = payment;
            return payment;
        }

        @Override
        public Payment saveImmediately(Payment payment) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void saveReconcileSchedule(PaymentId paymentId, int attemptCount, LocalDateTime nextAttemptAt) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean saveReconcileScheduleIfDue(
            PaymentId paymentId, int expectedAttemptCount, LocalDateTime dueAt, LocalDateTime nextAttemptAt
        ) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class FakeOrderPersistence implements OrderLoadPort, OrderSavePort {

        private final Order stored;
        private final FakePaymentPersistence paymentPersistence;
        private Order lastSaved;
        private Integer lockedLoadsAtFirstOrderLoad;
        private int plainLoads;
        private int lockedLoads;

        private FakeOrderPersistence(Order stored, FakePaymentPersistence paymentPersistence) {
            this.stored = stored;
            this.paymentPersistence = paymentPersistence;
        }

        @Override
        public Optional<Order> findByIdIncludingDeleted(OrderId orderId) {
            plainLoads++;
            recordFirstOrderLoad();
            return Optional.of(stored);
        }

        @Override
        public Optional<Order> findByIdIncludingDeletedForUpdate(OrderId orderId) {
            lockedLoads++;
            recordFirstOrderLoad();
            return Optional.of(stored);
        }

        private void recordFirstOrderLoad() {
            if (lockedLoadsAtFirstOrderLoad == null) {
                lockedLoadsAtFirstOrderLoad = paymentPersistence.lockedLoads;
            }
        }

        @Override
        public List<OrderId> findAllAbandonedPendingIds(LocalDateTime createdBefore, int limit) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean existsInProgressByMemberId(MemberId memberId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Order save(Order order) {
            this.lastSaved = order;
            return order;
        }
    }

    private static final class DomainEventPublisherStub implements DomainEventPublisher {

        private final List<Object> published = new ArrayList<>();

        @Override
        public void publish(Object event) {
            published.add(event);
        }
    }
}
