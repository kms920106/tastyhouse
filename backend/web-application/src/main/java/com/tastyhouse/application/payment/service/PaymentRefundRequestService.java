package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.payment.event.RefundRequestedEvent;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentRefund;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.domain.payment.model.RefundStatus;
import com.tastyhouse.domain.payment.vo.Amount;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.order.service.OrderTransitionService;
import com.tastyhouse.application.payment.port.in.PaymentRefundRequestCommand;
import com.tastyhouse.application.payment.port.in.PaymentRefundRequestUseCase;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentRefundLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentRefundSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.exception.WebErrorCode;

@Service
@Transactional
class PaymentRefundRequestService implements PaymentRefundRequestUseCase {

    private final PaymentLoadPort paymentLoadPort;
    private final PaymentRefundLoadPort paymentRefundLoadPort;
    private final PaymentRefundSavePort paymentRefundSavePort;
    private final OrderTransitionService orderTransitionService;
    private final DomainEventPublisher domainEventPublisher;

    public PaymentRefundRequestService(
        PaymentLoadPort paymentLoadPort,
        PaymentRefundLoadPort paymentRefundLoadPort,
        PaymentRefundSavePort paymentRefundSavePort,
        OrderTransitionService orderTransitionService,
        DomainEventPublisher domainEventPublisher
    ) {
        this.paymentLoadPort = paymentLoadPort;
        this.paymentRefundLoadPort = paymentRefundLoadPort;
        this.paymentRefundSavePort = paymentRefundSavePort;
        this.orderTransitionService = orderTransitionService;
        this.domainEventPublisher = domainEventPublisher;
    }

    @Override
    public Long requestRefund(PaymentRefundRequestCommand command) {
        MemberId memberId = MemberId.of(command.memberId());
        PaymentId paymentId = PaymentId.of(command.paymentId());
        int refundAmount = command.refundAmount();
        String refundReason = command.refundReason();

        Payment payment = paymentLoadPort.findByIdForUpdate(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND));
        Order order = orderTransitionService.loadOwnedBy(
            payment.getOrderId(), memberId, ApplicationErrorCode.PAYMENT_ACCESS_DENIED
        );

        if (payment.getPaymentStatus() != PaymentStatus.COMPLETED) {
            throw new ApplicationException(WebErrorCode.PAYMENT_NOT_COMPLETED);
        }

        if (!order.getOrderStatus().allowsRefundRequest()) {
            throw new ApplicationException(WebErrorCode.PAYMENT_REFUND_ORDER_STATUS_INVALID);
        }

        long requestedAmount = paymentRefundLoadPort.findRefundAmountSum(
            paymentId, RefundStatus.limitOccupyingStatuses()
        );
        if (requestedAmount + refundAmount > payment.getAmount().value()) {
            throw new ApplicationException(WebErrorCode.PAYMENT_REFUND_AMOUNT_EXCEEDED);
        }

        Amount amount = new Amount(refundAmount);
        PaymentRefund savedRefund = paymentRefundSavePort.save(
            PaymentRefund.create(paymentId, amount, refundReason)
        );

        domainEventPublisher.publish(new RefundRequestedEvent(
            savedRefund.getPaymentRefundId(),
            paymentId,
            memberId,
            amount,
            refundReason,
            LocalDateTime.now()
        ));

        return savedRefund.getPaymentRefundId().value();
    }
}
