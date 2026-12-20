package com.tastyhouse.application.payment.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.event.PaymentCancelledEvent;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.domain.payment.model.PaymentCancellationTarget;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.coupon.service.CouponIssueService;
import com.tastyhouse.application.order.service.OrderTransitionService;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentSavePort;
import com.tastyhouse.application.point.service.PointLedgerService;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

@Service
class PaymentCancellationService {

    static final String ADMIN_UNPAID_POINT_REFUND_REASON = "관리자 주문 취소 환불";

    static final Duration CANCEL_CLAIM_LEASE = Duration.ofMinutes(2);

    private final PaymentLoadPort paymentLoadPort;
    private final PaymentSavePort paymentSavePort;
    private final OrderTransitionService orderTransitionService;
    private final CouponIssueService couponIssueService;
    private final PointLedgerService pointLedgerService;
    private final PaymentBenefitSettlementService paymentBenefitSettlementService;
    private final DomainEventPublisher domainEventPublisher;

    public PaymentCancellationService(
        PaymentLoadPort paymentLoadPort,
        PaymentSavePort paymentSavePort,
        OrderTransitionService orderTransitionService,
        CouponIssueService couponIssueService,
        PointLedgerService pointLedgerService,
        PaymentBenefitSettlementService paymentBenefitSettlementService,
        DomainEventPublisher domainEventPublisher
    ) {
        this.paymentLoadPort = paymentLoadPort;
        this.paymentSavePort = paymentSavePort;
        this.orderTransitionService = orderTransitionService;
        this.couponIssueService = couponIssueService;
        this.pointLedgerService = pointLedgerService;
        this.paymentBenefitSettlementService = paymentBenefitSettlementService;
        this.domainEventPublisher = domainEventPublisher;
    }

    public PaymentCancellationTarget prepareCancellation(PaymentCancellationActor actor, PaymentId paymentId) {
        Payment payment = loadPayment(paymentId);
        Order order = loadOrder(actor, payment.getOrderId());

        PaymentCancelCode cancelCode = resolveCancelCode(order.getOrderStatus());
        if (cancelCode != PaymentCancelCode.SUCCESS) {
            return PaymentCancellationTarget.rejected(cancelCode);
        }

        return PaymentCancellationTarget.cancellable(
            isPgCancelRequired(payment),
            payment.getPgProvider(),
            payment.getPgTid(),
            payment.getPgOrderId(),
            payment.getAmount().value()
        );
    }

    public PaymentCancelCode applyCancellation(
        PaymentCancellationActor actor,
        PaymentId paymentId,
        String cancelReason,
        boolean pgCancelRequiredAtPrepare
    ) {
        Payment payment = loadPaymentForUpdate(paymentId);
        Order order = loadOrderForUpdate(actor, payment.getOrderId());

        PaymentCancelCode cancelCode = resolveCancelCode(order.getOrderStatus());
        if (cancelCode != PaymentCancelCode.SUCCESS) {
            return cancelCode;
        }

        if (isAwaitingPgResult(payment)) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);
        }

        if (!pgCancelRequiredAtPrepare && isPgCancelRequired(payment)) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);
        }

        LocalDateTime now = LocalDateTime.now();
        payment.cancel(cancelReason, now);

        paymentSavePort.save(payment);
        orderTransitionService.cancel(order);

        paymentBenefitSettlementService.register(PaymentBenefitSettlement.createCancellation(
            paymentId,
            order.getMemberId(),
            order.getMemberCouponId(),
            orZero(order.getUsedPoint()),
            orZero(order.getEarnedPoint())
        ));

        domainEventPublisher.publish(new PaymentCancelledEvent(
            paymentId,
            payment.getOrderId(),
            order.getMemberId(),
            order.getUsedPoint(),
            order.getEarnedPoint(),
            order.getMemberCouponId(),
            cancelReason,
            now
        ));

        return PaymentCancelCode.SUCCESS;
    }

    public Optional<LocalDateTime> claimCancellation(PaymentId paymentId, LocalDateTime now) {
        LocalDateTime claimedUntil = now.plus(CANCEL_CLAIM_LEASE).truncatedTo(ChronoUnit.SECONDS);
        if (!paymentSavePort.saveCancelClaimIfFree(paymentId, now, claimedUntil)) {
            return Optional.empty();
        }
        return Optional.of(claimedUntil);
    }

    public void releaseCancellationClaim(PaymentId paymentId, LocalDateTime claimedUntil) {
        paymentSavePort.expireCancelClaimIfMatches(paymentId, claimedUntil);
    }

    public boolean isPaymentCancelled(PaymentId paymentId) {
        return loadPayment(paymentId).getPaymentStatus() == PaymentStatus.CANCELLED;
    }

    public AdminCancellationPlan prepareByOrder(OrderId orderId) {
        Order order = orderTransitionService.load(orderId);
        order.validateCancellable();

        return paymentLoadPort.findByOrderId(orderId)
            .filter(payment -> payment.getPaymentStatus() != PaymentStatus.FAILED)
            .map(payment -> new AdminCancellationPlan(payment.getPaymentId()))
            .orElseGet(() -> new AdminCancellationPlan(null));
    }

    public PaymentCancelCode cancelUnpaid(OrderId orderId) {
        Optional<Payment> payment = paymentLoadPort.findByOrderIdForUpdate(orderId);
        Order order = orderTransitionService.loadForUpdate(orderId);

        PaymentCancelCode cancelCode = resolveCancelCode(order.getOrderStatus());
        if (cancelCode != PaymentCancelCode.SUCCESS) {
            return cancelCode;
        }

        if (payment.isPresent() && payment.get().getPaymentStatus() != PaymentStatus.FAILED) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);
        }

        orderTransitionService.cancel(order);

        if (order.getMemberCouponId() != null) {
            couponIssueService.restoreCoupon(order.getMemberCouponId());
        }

        int usedPoint = order.getUsedPoint() == null ? 0 : order.getUsedPoint();
        if (usedPoint > 0) {
            pointLedgerService.refundPoints(order.getMemberId(), usedPoint, ADMIN_UNPAID_POINT_REFUND_REASON);
        }

        return PaymentCancelCode.SUCCESS;
    }

    private static int orZero(Integer point) {
        return point == null ? 0 : point;
    }

    private Order loadOrder(PaymentCancellationActor actor, OrderId orderId) {
        if (actor.requiresOwnership()) {
            return orderTransitionService.loadOwnedBy(orderId, actor.memberId(), ApplicationErrorCode.PAYMENT_ACCESS_DENIED);
        }
        return orderTransitionService.load(orderId);
    }

    private Order loadOrderForUpdate(PaymentCancellationActor actor, OrderId orderId) {
        if (actor.requiresOwnership()) {
            return orderTransitionService.loadOwnedByForUpdate(
                orderId, actor.memberId(), ApplicationErrorCode.PAYMENT_ACCESS_DENIED
            );
        }
        return orderTransitionService.loadForUpdate(orderId);
    }

    private Payment loadPayment(PaymentId paymentId) {
        return paymentLoadPort.findById(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND));
    }

    private Payment loadPaymentForUpdate(PaymentId paymentId) {
        return paymentLoadPort.findByIdForUpdate(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND));
    }

    private PaymentCancelCode resolveCancelCode(OrderStatus orderStatus) {
        return switch (orderStatus) {
            case PREPARING -> PaymentCancelCode.ALREADY_PREPARING;
            case CANCELLED -> PaymentCancelCode.ALREADY_CANCELLED;
            case COMPLETED -> PaymentCancelCode.ORDER_COMPLETED;
            case PENDING, CONFIRMED -> PaymentCancelCode.SUCCESS;
        };
    }

    private boolean isAwaitingPgResult(Payment payment) {
        return payment.getPaymentStatus() == PaymentStatus.PENDING
            && payment.getPgProvider() != null;
    }

    private boolean isPgCancelRequired(Payment payment) {
        return payment.getPgProvider() != null
            && payment.getPaymentStatus() == PaymentStatus.COMPLETED;
    }
}
