package com.tastyhouse.application.order.service;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.application.coupon.service.CouponIssueService;
import com.tastyhouse.application.order.port.in.CancelAbandonedOrderUseCase;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentSavePort;
import com.tastyhouse.application.point.service.PointLedgerService;

@Service
class AbandonedOrderCancelService implements CancelAbandonedOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(AbandonedOrderCancelService.class);

    private static final String POINT_REFUND_REASON = "미결제 주문 자동 취소 환불";

    private final PaymentLoadPort paymentLoadPort;
    private final PaymentSavePort paymentSavePort;
    private final OrderLoadPort orderLoadPort;
    private final OrderTransitionService orderTransitionService;
    private final PointLedgerService pointLedgerService;
    private final CouponIssueService couponIssueService;

    public AbandonedOrderCancelService(
        PaymentLoadPort paymentLoadPort,
        PaymentSavePort paymentSavePort,
        OrderLoadPort orderLoadPort,
        OrderTransitionService orderTransitionService,
        PointLedgerService pointLedgerService,
        CouponIssueService couponIssueService
    ) {
        this.paymentLoadPort = paymentLoadPort;
        this.paymentSavePort = paymentSavePort;
        this.orderLoadPort = orderLoadPort;
        this.orderTransitionService = orderTransitionService;
        this.pointLedgerService = pointLedgerService;
        this.couponIssueService = couponIssueService;
    }

    @Override
    @Transactional
    public boolean cancelAbandonedOrder(Long orderId) {
        OrderId id = OrderId.of(orderId);
        Optional<Payment> payment = paymentLoadPort.findByOrderIdForUpdate(id);
        Optional<Order> found = orderLoadPort.findByIdIncludingDeletedForUpdate(id);
        if (found.isEmpty()) {
            log.warn("미결제 주문 자동 취소 대상이 사라져 건너뜀 — orderId={}", orderId);
            return false;
        }

        Order order = found.get();
        if (!isAbandoned(order, payment)) {
            log.info("미결제 주문 자동 취소 재판정에서 탈락해 건너뜀 — orderId={}, orderStatus={}, paymentStatus={}",
                orderId, order.getOrderStatus(), payment.map(Payment::getPaymentStatus).orElse(null));
            return false;
        }

        payment.filter(p -> p.getPaymentStatus() == PaymentStatus.PENDING).ifPresent(p -> {
            p.fail();
            paymentSavePort.save(p);
        });

        orderTransitionService.cancel(order);
        returnBenefits(order);
        return true;
    }

    private void returnBenefits(Order order) {
        int usedPoint = order.getUsedPoint() == null ? 0 : order.getUsedPoint();
        if (usedPoint > 0) {
            pointLedgerService.refundPoints(order.getMemberId(), usedPoint, POINT_REFUND_REASON);
        }

        if (order.getMemberCouponId() != null) {
            couponIssueService.restoreCoupon(order.getMemberCouponId());
        }
    }

    private static boolean isAbandoned(Order order, Optional<Payment> payment) {
        if (order.getOrderStatus() != OrderStatus.PENDING) {
            return false;
        }
        return payment.map(AbandonedOrderCancelService::isAbandonedPayment).orElse(true);
    }

    private static boolean isAbandonedPayment(Payment payment) {
        return switch (payment.getPaymentStatus()) {
            case FAILED -> true;
            case PENDING -> payment.getPgProvider() == null && !payment.getPaymentMethod().isOnSite();
            case COMPLETED, CANCELLED -> false;
        };
    }
}
