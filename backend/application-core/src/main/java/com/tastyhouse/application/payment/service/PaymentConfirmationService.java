package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.event.PaymentCompletedEvent;
import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentMethod;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.domain.payment.model.PgProvider;
import com.tastyhouse.domain.payment.model.TossPaymentRecord;
import com.tastyhouse.domain.payment.vo.Amount;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.domain.payment.vo.PgOrderId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.order.service.OrderTransitionService;
import com.tastyhouse.application.payment.port.out.PgConfirmFailure;
import com.tastyhouse.application.payment.port.out.PgConfirmResult;
import com.tastyhouse.application.payment.port.out.TossPaymentDetail;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentSavePort;
import com.tastyhouse.application.payment.port.out.write.TossPaymentRecordSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

@Service
public class PaymentConfirmationService {

    private static final Logger log = LoggerFactory.getLogger(PaymentConfirmationService.class);

    private static final int CASH_POINT_EARN_RATE = 10;

    private static final int RECONCILE_SETTLE_MINUTES = 10;

    private final PaymentLoadPort paymentLoadPort;
    private final PaymentSavePort paymentSavePort;
    private final TossPaymentRecordSavePort tossPaymentRecordSavePort;
    private final OrderTransitionService orderTransitionService;
    private final PaymentBenefitSettlementService paymentBenefitSettlementService;
    private final DomainEventPublisher domainEventPublisher;

    public PaymentConfirmationService(
        PaymentLoadPort paymentLoadPort,
        PaymentSavePort paymentSavePort,
        TossPaymentRecordSavePort tossPaymentRecordSavePort,
        OrderTransitionService orderTransitionService,
        PaymentBenefitSettlementService paymentBenefitSettlementService,
        DomainEventPublisher domainEventPublisher
    ) {
        this.paymentLoadPort = paymentLoadPort;
        this.paymentSavePort = paymentSavePort;
        this.tossPaymentRecordSavePort = tossPaymentRecordSavePort;
        this.orderTransitionService = orderTransitionService;
        this.paymentBenefitSettlementService = paymentBenefitSettlementService;
        this.domainEventPublisher = domainEventPublisher;
    }

    public PaymentId open(MemberId memberId, OrderId orderId, PaymentMethod paymentMethod) {
        Order order = orderTransitionService.loadOwnedBy(orderId, memberId, ApplicationErrorCode.PAYMENT_ORDER_ACCESS_DENIED);

        if (order.getOrderStatus() != OrderStatus.PENDING) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_INVALID_ORDER_STATUS);
        }

        if (paymentLoadPort.existsByOrderId(orderId)) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_ALREADY_IN_PROGRESS);
        }

        Payment payment = Payment.create(
            orderId,
            paymentMethod,
            new Amount(order.getFinalAmount()),
            PgOrderId.generate()
        );
        try {
            return paymentSavePort.saveImmediately(payment).getPaymentId();
        } catch (UniqueConstraintConflictException e) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_ALREADY_IN_PROGRESS);
        }
    }

    public PgConfirmationTarget preparePgConfirmation(MemberId memberId, String pgOrderId, int amount) {
        Payment payment = paymentLoadPort.findByPgOrderId(pgOrderId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND));

        orderTransitionService.loadOwnedBy(payment.getOrderId(), memberId, ApplicationErrorCode.PAYMENT_ACCESS_DENIED);

        if (payment.getPaymentStatus() != PaymentStatus.PENDING) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_NOT_PENDING_APPROVAL);
        }

        if (!payment.getAmount().value().equals(amount)) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        return new PgConfirmationTarget(payment.getId(), pgOrderId, amount);
    }

    public PgConfirmAttempt recordPgAttempt(String pgOrderId, PgProvider pgProvider) {
        Payment payment = loadForUpdate(pgOrderId);
        if (payment.getPaymentStatus() != PaymentStatus.PENDING) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_NOT_PENDING_APPROVAL);
        }
        Order order = orderTransitionService.loadForUpdate(payment.getOrderId());
        if (order.getOrderStatus() != OrderStatus.PENDING) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_INVALID_ORDER_STATUS);
        }
        PgConfirmAttempt attempt = resolvePgAttempt(payment.getPaymentId());
        payment.recordPgAttempt(pgProvider);
        paymentSavePort.save(payment);
        paymentSavePort.saveReconcileSchedule(
            payment.getPaymentId(), 0, LocalDateTime.now().plusMinutes(RECONCILE_SETTLE_MINUTES)
        );
        return attempt;
    }

    public void releasePgAttempt(String pgOrderId, PgConfirmAttempt attempt) {
        Payment payment = paymentLoadPort.findByPgOrderId(pgOrderId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND));
        paymentSavePort.expirePgAttemptTokenIfMatches(payment.getPaymentId(), attempt.token());
    }

    public PgReconcileResult applyPgConfirmation(
        MemberId memberId,
        PgProvider pgProvider,
        String pgOrderId,
        PgConfirmResult result
    ) {
        Payment payment = loadForUpdate(pgOrderId);

        Order order = orderTransitionService.loadOwnedByForUpdate(
            payment.getOrderId(), memberId, ApplicationErrorCode.PAYMENT_ACCESS_DENIED
        );

        if (isAlreadyAppliedApproval(payment, result)) {
            return new PgReconcileResult(payment.getPaymentId(), PgReconcileOutcome.ALREADY_COMPLETED);
        }

        if (isNotAwaitingPgApproval(payment.getPaymentStatus())) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_NOT_PENDING_APPROVAL);
        }

        if (hasDifferentAmount(payment, result)) {
            return rejectAmountMismatch("승인", payment, pgOrderId, result);
        }

        recordTossDetail(payment.getPaymentId(), result.detail());

        if (!order.getOrderStatus().canTransitionTo(OrderStatus.CONFIRMED)) {
            log.error(
                "{} PG 승인을 받았으나 주문을 확정할 수 없어 반영하지 않음(환불 필요) — pgOrderId={}, paymentId={}, orderStatus={}, paymentKey={}",
                PaymentLogMarkers.PG_DB_MISMATCH, pgOrderId, payment.getId(), order.getOrderStatus(), result.paymentKey()
            );
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_INVALID_ORDER_STATUS);
        }

        Payment savedPayment = markApproved(payment, pgProvider, pgOrderId, result);
        confirmOrderAndPublish(savedPayment, order, memberId);
        return new PgReconcileResult(savedPayment.getPaymentId(), PgReconcileOutcome.COMPLETED);
    }

    public PgReconcileResult reconcileApproved(String pgOrderId, PgProvider pgProvider, PgConfirmResult approval) {
        Payment payment = loadForUpdate(pgOrderId);

        if (payment.getPaymentStatus() == PaymentStatus.COMPLETED) {
            return new PgReconcileResult(payment.getPaymentId(), PgReconcileOutcome.ALREADY_COMPLETED);
        }

        if (isNotAwaitingPgApproval(payment.getPaymentStatus())) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_NOT_PENDING_APPROVAL);
        }

        if (hasDifferentAmount(payment, approval)) {
            return rejectAmountMismatch("조회", payment, pgOrderId, approval);
        }

        recordTossDetail(payment.getPaymentId(), approval.detail());

        Order order = orderTransitionService.loadForUpdate(payment.getOrderId());
        Payment savedPayment = markApproved(payment, pgProvider, pgOrderId, approval);

        if (!order.getOrderStatus().canTransitionTo(OrderStatus.CONFIRMED)) {
            log.error(
                "{} PG 조회로 승인을 확인했으나 주문을 확정할 수 없어 결제만 완료로 반영(환불 필요) — pgOrderId={}, paymentId={}, orderStatus={}, paymentKey={}",
                PaymentLogMarkers.PG_DB_MISMATCH, pgOrderId, payment.getId(), order.getOrderStatus(), approval.paymentKey()
            );
            return new PgReconcileResult(savedPayment.getPaymentId(), PgReconcileOutcome.ORDER_NOT_CONFIRMABLE);
        }

        confirmOrderAndPublish(savedPayment, order, order.getMemberId());
        return new PgReconcileResult(savedPayment.getPaymentId(), PgReconcileOutcome.COMPLETED);
    }

    public void failPgConfirmation(String pgOrderId, PgConfirmResult result) {
        Payment payment = loadForUpdate(pgOrderId);

        recordTossDetail(payment.getPaymentId(), result.detail());

        if (result.failure() == PgConfirmFailure.UNKNOWN) {
            log.warn(
                "{} PG 승인 결과를 확인하지 못해 결제 상태를 바꾸지 않음 — pgOrderId={}, paymentId={}, paymentStatus={}, errorCode={}",
                PaymentLogMarkers.PG_CONFIRM_UNKNOWN, pgOrderId, payment.getId(), payment.getPaymentStatus(), result.errorCode()
            );
            return;
        }

        if (result.failure() != PgConfirmFailure.REJECTED) {
            return;
        }

        if (payment.getPaymentStatus() != PaymentStatus.PENDING) {
            return;
        }

        payment.fail();
        paymentSavePort.save(payment);
    }

    public PaymentId completeOnSitePayment(ShopId shopId, PaymentId paymentId) {
        Payment payment = paymentLoadPort.findByIdForUpdate(paymentId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND));

        Order order = orderTransitionService.loadForUpdate(payment.getOrderId());
        if (!shopId.equals(order.getShopId())) {
            throw new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND);
        }

        if (payment.getPaymentStatus() != PaymentStatus.PENDING) {
            throw new DomainException(DomainErrorCode.PAYMENT_NOT_PENDING);
        }

        if (!payment.getPaymentMethod().isOnSite()) {
            throw new ApplicationException(ApplicationErrorCode.PAYMENT_NOT_ON_SITE);
        }

        LocalDateTime now = LocalDateTime.now();
        payment.complete(null, now, null);
        order.updateEarnedPoint(calculateEarnedPoint(payment.getAmount()));

        Payment savedPayment = paymentSavePort.save(payment);
        orderTransitionService.confirm(order);

        paymentBenefitSettlementService.register(PaymentBenefitSettlement.createOnSiteEarn(
            savedPayment.getPaymentId(),
            order.getMemberId(),
            order.getEarnedPoint()
        ));

        domainEventPublisher.publish(new PaymentCompletedEvent(
            savedPayment.getPaymentId(),
            savedPayment.getOrderId(),
            order.getMemberId(),
            savedPayment.getAmount(),
            savedPayment.getPaymentMethod(),
            true,
            now
        ));

        return savedPayment.getPaymentId();
    }

    public int calculateEarnedPoint(Amount amount) {
        return (int) (amount.value() * CASH_POINT_EARN_RATE / 100.0);
    }

    public int earnRate() {
        return CASH_POINT_EARN_RATE;
    }

    private Payment loadForUpdate(String pgOrderId) {
        return paymentLoadPort.findByPgOrderIdForUpdate(pgOrderId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PAYMENT_NOT_FOUND));
    }

    private PgConfirmAttempt resolvePgAttempt(PaymentId paymentId) {
        return paymentLoadPort.findPgAttemptTokenForUpdate(paymentId)
            .map(PgConfirmAttempt::new)
            .orElseGet(() -> issuePgAttempt(paymentId));
    }

    private PgConfirmAttempt issuePgAttempt(PaymentId paymentId) {
        PgConfirmAttempt attempt = new PgConfirmAttempt(UUID.randomUUID().toString());
        paymentSavePort.savePgAttemptToken(paymentId, attempt.token());
        return attempt;
    }

    private boolean hasDifferentAmount(Payment payment, PgConfirmResult approval) {
        return approval.totalAmount() == null || !approval.totalAmount().equals(payment.getAmount().value());
    }

    private PgReconcileResult rejectAmountMismatch(String route, Payment payment, String pgOrderId, PgConfirmResult approval) {
        log.error(
            "{} PG 승인을 확인했으나 금액이 결제와 달라 반영하지 않음 — route={}, pgOrderId={}, paymentId={}, paymentAmount={}, pgAmount={}, paymentKey={}",
            PaymentLogMarkers.PG_DB_MISMATCH, route, pgOrderId, payment.getId(), payment.getAmount().value(),
            approval.totalAmount(), approval.paymentKey()
        );
        return new PgReconcileResult(payment.getPaymentId(), PgReconcileOutcome.AMOUNT_MISMATCH);
    }

    private boolean isAlreadyAppliedApproval(Payment payment, PgConfirmResult result) {
        return payment.getPaymentStatus() == PaymentStatus.COMPLETED
            && payment.getPgTid() != null
            && payment.getPgTid().equals(result.paymentKey());
    }

    private Payment markApproved(Payment payment, PgProvider pgProvider, String pgOrderId, PgConfirmResult result) {
        payment.updatePgInfo(pgProvider, result.paymentKey(), pgOrderId);

        if (result.cardCompany() != null) {
            payment.updateCardInfo(result.cardCompany(), result.cardNumber(), result.installmentPlanMonths());
        }

        payment.complete(result.paymentKey(), result.approvedAt(), result.receiptUrl());
        return paymentSavePort.save(payment);
    }

    private void confirmOrderAndPublish(Payment savedPayment, Order order, MemberId memberId) {
        orderTransitionService.confirm(order);

        domainEventPublisher.publish(new PaymentCompletedEvent(
            savedPayment.getPaymentId(),
            savedPayment.getOrderId(),
            memberId,
            savedPayment.getAmount(),
            savedPayment.getPaymentMethod(),
            false,
            savedPayment.getApprovedAt()
        ));
    }

    private boolean isNotAwaitingPgApproval(PaymentStatus paymentStatus) {
        return paymentStatus != PaymentStatus.PENDING && paymentStatus != PaymentStatus.FAILED;
    }

    private void recordTossDetail(PaymentId paymentId, TossPaymentDetail detail) {
        if (detail == null) {
            return;
        }
        tossPaymentRecordSavePort.save(toTossPaymentRecord(paymentId, detail));
    }

    private TossPaymentRecord toTossPaymentRecord(PaymentId paymentId, TossPaymentDetail detail) {
        return TossPaymentRecord.create(
            paymentId,
            detail.version(),
            detail.paymentKey(),
            detail.type(),
            detail.orderId(),
            detail.orderName(),
            detail.mId(),
            detail.currency(),
            detail.method(),
            detail.totalAmount(),
            detail.balanceAmount(),
            detail.status(),
            detail.requestedAt(),
            detail.approvedAt(),
            detail.useEscrow(),
            detail.lastTransactionKey(),
            detail.suppliedAmount(),
            detail.vat(),
            detail.cultureExpense(),
            detail.taxFreeAmount(),
            detail.taxExemptionAmount(),
            detail.partialCancelable(),
            detail.cardAmount(),
            detail.cardIssuerCode(),
            detail.cardAcquirerCode(),
            detail.cardNumber(),
            detail.cardInstallmentPlanMonths(),
            detail.cardApproveNo(),
            detail.cardUseCardPoint(),
            detail.cardType(),
            detail.cardOwnerType(),
            detail.cardAcquireStatus(),
            detail.cardInterestFree(),
            detail.cardInterestPayer(),
            detail.virtualAccountType(),
            detail.virtualAccountNumber(),
            detail.virtualAccountBankCode(),
            detail.virtualAccountCustomerName(),
            detail.virtualAccountDueDate(),
            detail.virtualAccountRefundStatus(),
            detail.virtualAccountExpired(),
            detail.virtualAccountSettlementStatus(),
            detail.mobilePhoneCustomerMobilePhone(),
            detail.mobilePhoneSettlementStatus(),
            detail.mobilePhoneReceiptUrl(),
            detail.transferBankCode(),
            detail.transferSettlementStatus(),
            detail.easyPayProvider(),
            detail.easyPayAmount(),
            detail.easyPayDiscountAmount(),
            detail.receiptUrl(),
            detail.checkoutUrl(),
            detail.failureCode(),
            detail.failureMessage(),
            detail.country()
        );
    }
}
