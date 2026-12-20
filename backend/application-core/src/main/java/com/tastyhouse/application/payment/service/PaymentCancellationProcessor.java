package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.domain.payment.model.PaymentCancellationTarget;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.PgCancelFailure;
import com.tastyhouse.application.payment.port.out.PgCancelLookupResult;
import com.tastyhouse.application.payment.port.out.PgCancelLookupStatus;
import com.tastyhouse.application.payment.port.out.PgCancelResult;
import com.tastyhouse.application.payment.port.out.PgPaymentGatewayPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

@Service
class PaymentCancellationProcessor {

    private static final Logger log = LoggerFactory.getLogger(PaymentCancellationProcessor.class);

    private final PaymentCancellationExecutor paymentCancellationExecutor;
    private final PgPaymentGatewayPort pgPaymentGateway;

    public PaymentCancellationProcessor(
        PaymentCancellationExecutor paymentCancellationExecutor,
        PgPaymentGatewayPort pgPaymentGateway
    ) {
        this.paymentCancellationExecutor = paymentCancellationExecutor;
        this.pgPaymentGateway = pgPaymentGateway;
    }

    public PaymentCancelCode cancelByAdmin(OrderId orderId, String cancelReason) {
        AdminCancellationPlan plan = paymentCancellationExecutor.prepareByOrderInNewTx(orderId);
        if (plan.isUnpaid()) {
            return paymentCancellationExecutor.cancelUnpaidInNewTx(orderId);
        }
        return cancel(PaymentCancellationActor.admin(), plan.paymentId(), cancelReason);
    }

    public PaymentCancelCode cancel(PaymentCancellationActor actor, PaymentId paymentId, String cancelReason) {
        Long id = paymentId.value();

        PaymentCancellationTarget target = paymentCancellationExecutor.prepareInNewTx(actor, paymentId);
        if (target.isRejected()) {
            log.error("결제 취소 실패 — paymentId={}, cancelCode={}", id, target.rejectCode());
            return target.rejectCode();
        }

        String pgProvider = target.pgProvider() == null ? null : target.pgProvider().name();
        boolean pgCancelAttempted = target.pgCancelRequired() && pgPaymentGateway.supports(pgProvider);
        boolean recovered = false;
        if (pgCancelAttempted) {
            Optional<LocalDateTime> claim = paymentCancellationExecutor.claimInNewTx(paymentId, LocalDateTime.now());
            if (claim.isEmpty()) {
                return rejectUnclaimed(paymentId);
            }
            LocalDateTime claimedUntil = claim.get();

            Optional<PgCancelResult> cancelResult = requestPgCancel(
                pgProvider, target.pgTid(), cancelReason, target.refundableAmount()
            );
            if (cancelResult.isEmpty()) {
                if (!lookupCanceled(id, pgProvider, target, PgCancelFailure.UNKNOWN)) {
                    releaseClaim(paymentId, claimedUntil);
                    log.error("결제 취소 실패 — paymentId={}, cancelCode={}", id, PaymentCancelCode.CANCEL_FAILED);
                    return PaymentCancelCode.CANCEL_FAILED;
                }
                recovered = true;
            } else {
                PgCancelResult pgCancelResult = cancelResult.get();
                if (!pgCancelResult.success()) {
                    if (pgCancelResult.failure() == PgCancelFailure.CONCURRENT_REQUEST) {
                        if (!isCanceledAtPg(id, pgProvider, target)) {
                            releaseClaim(paymentId, claimedUntil);
                            log.warn(
                                "결제 취소 — 같은 결제의 다른 취소 요청이 처리 중이라 취소 미확인 — paymentId={}, pgTid={}, pgOrderId={}, errorCode={}",
                                id, target.pgTid(), target.pgOrderId(), pgCancelResult.errorCode()
                            );
                            throw new ApplicationException(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);
                        }
                    } else if (!resolvePgCancelFailure(id, pgProvider, target, pgCancelResult)) {
                        releaseClaim(paymentId, claimedUntil);
                        log.error("결제 취소 실패 — paymentId={}, cancelCode={}", id, PaymentCancelCode.CANCEL_FAILED);
                        return PaymentCancelCode.CANCEL_FAILED;
                    }
                    recovered = true;
                }
            }
        }

        PaymentCancelCode cancelCode;
        try {
            cancelCode = paymentCancellationExecutor.applyInNewTx(
                actor, paymentId, cancelReason, target.pgCancelRequired()
            );
        } catch (RuntimeException e) {
            if (pgCancelAttempted) {
                log.error(
                    "{} {} 후 DB 반영 실패 — pgProvider={}, paymentId={}, pgTid={}",
                    PaymentLogMarkers.PG_DB_MISMATCH, pgCancelConfirmation(recovered),
                    target.pgProvider(), id, target.pgTid(), e
                );
            }
            throw e;
        }

        if (cancelCode != PaymentCancelCode.SUCCESS) {
            if (pgCancelAttempted && isConsistentlyCancelled(paymentId, cancelCode)) {
                log.warn("결제 취소 — 다른 요청이 이미 취소 반영 — paymentId={}, cancelCode={}", id, cancelCode);
                return cancelCode;
            }
            if (pgCancelAttempted) {
                log.error(
                    "{} {} 후 재판정 거절 — pgProvider={}, paymentId={}, pgTid={}, cancelCode={}",
                    PaymentLogMarkers.PG_DB_MISMATCH, pgCancelConfirmation(recovered),
                    target.pgProvider(), id, target.pgTid(), cancelCode
                );
            }
            log.error("결제 취소 실패 — paymentId={}, cancelCode={}", id, cancelCode);
        }
        return cancelCode;
    }

    private PaymentCancelCode rejectUnclaimed(PaymentId paymentId) {
        if (paymentCancellationExecutor.isPaymentCancelledInNewTx(paymentId)) {
            log.warn("결제 취소 — 다른 요청이 이미 취소 반영 — paymentId={}, cancelCode={}",
                paymentId.value(), PaymentCancelCode.ALREADY_CANCELLED);
            return PaymentCancelCode.ALREADY_CANCELLED;
        }
        log.warn("결제 취소 — 같은 결제의 다른 취소 요청이 PG 취소 차례를 쥐고 있어 취소 미확인 — paymentId={}",
            paymentId.value());
        throw new ApplicationException(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);
    }

    private void releaseClaim(PaymentId paymentId, LocalDateTime claimedUntil) {
        try {
            paymentCancellationExecutor.releaseClaimInNewTx(paymentId, claimedUntil);
        } catch (RuntimeException e) {
            log.warn("결제 취소 차례 해제 실패(리스 만료로 회복) — paymentId={}, claimedUntil={}",
                paymentId.value(), claimedUntil, e);
        }
    }

    private Optional<PgCancelResult> requestPgCancel(
        String pgProvider,
        String pgTid,
        String cancelReason,
        Integer refundableAmount
    ) {
        try {
            PgCancelResult cancelResult = pgPaymentGateway.cancelPayment(pgProvider, pgTid, cancelReason, refundableAmount);
            if (!cancelResult.success() && cancelResult.failure() == PgCancelFailure.REJECTED) {
                log.error("PG 취소 거절 — pgProvider={}, pgTid={}, errorCode={}, errorMessage={}",
                    pgProvider, pgTid, cancelResult.errorCode(), cancelResult.errorMessage());
            } else if (!cancelResult.success()) {
                log.warn("PG 취소 실패 — pgProvider={}, pgTid={}, failure={}, errorCode={}, errorMessage={}",
                    pgProvider, pgTid, cancelResult.failure(), cancelResult.errorCode(), cancelResult.errorMessage());
            }
            return Optional.of(cancelResult);
        } catch (Exception e) {
            log.error("PG 취소 요청 예외 — pgProvider={}, pgTid={}", pgProvider, pgTid, e);
            return Optional.empty();
        }
    }

    private boolean resolvePgCancelFailure(
        Long id,
        String pgProvider,
        PaymentCancellationTarget target,
        PgCancelResult cancelResult
    ) {
        if (cancelResult.failure() == null) {
            return false;
        }
        return switch (cancelResult.failure()) {
            case NOT_FOUND -> {
                log.error(
                    "{} PG에 결제 없음 — pgProvider={}, paymentId={}, pgTid={}, pgOrderId={}, errorCode={}",
                    PaymentLogMarkers.PG_CANCEL_NOT_FOUND, pgProvider, id, target.pgTid(), target.pgOrderId(),
                    cancelResult.errorCode()
                );
                yield false;
            }
            case REJECTED, CONCURRENT_REQUEST -> false;
            case ALREADY_CANCELED, BALANCE_MISMATCH, UNKNOWN -> lookupCanceled(id, pgProvider, target, cancelResult.failure());
        };
    }

    private boolean lookupCanceled(
        Long id,
        String pgProvider,
        PaymentCancellationTarget target,
        PgCancelFailure failure
    ) {
        if (target.pgOrderId() == null) {
            log.error("{} PG 취소 확인 조회 불가(주문번호 없음) — pgProvider={}, paymentId={}, pgTid={}, failure={}",
                PaymentLogMarkers.PG_CANCEL_UNKNOWN, pgProvider, id, target.pgTid(), failure);
            return false;
        }

        PgCancelLookupResult lookup;
        try {
            lookup = pgPaymentGateway.lookupCancellation(pgProvider, target.pgOrderId(), target.pgTid());
        } catch (Exception e) {
            log.error("{} PG 취소 확인 조회 예외 — pgProvider={}, paymentId={}, pgTid={}, pgOrderId={}, failure={}",
                PaymentLogMarkers.PG_CANCEL_UNKNOWN, pgProvider, id, target.pgTid(), target.pgOrderId(),
                failure, e);
            return false;
        }

        if (lookup.status() == PgCancelLookupStatus.CANCELED) {
            log.warn("PG 조회로 취소 확인 — pgProvider={}, paymentId={}, pgOrderId={}, failure={}, pgStatus={}",
                pgProvider, id, target.pgOrderId(), failure, lookup.pgStatus());
            return true;
        }

        log.error(
            "{} PG 취소 확인 실패 — pgProvider={}, paymentId={}, pgTid={}, pgOrderId={}, failure={}, lookupStatus={}, pgStatus={}",
            PaymentLogMarkers.PG_CANCEL_UNKNOWN, pgProvider, id, target.pgTid(), target.pgOrderId(),
            failure, lookup.status(), lookup.pgStatus()
        );
        return false;
    }

    private boolean isCanceledAtPg(Long id, String pgProvider, PaymentCancellationTarget target) {
        if (target.pgOrderId() == null) {
            return false;
        }
        try {
            PgCancelLookupResult lookup = pgPaymentGateway.lookupCancellation(pgProvider, target.pgOrderId(), target.pgTid());
            return lookup.status() == PgCancelLookupStatus.CANCELED;
        } catch (Exception e) {
            log.warn("PG 취소 확인 조회 예외(동시 취소 요청) — pgProvider={}, paymentId={}, pgOrderId={}",
                pgProvider, id, target.pgOrderId(), e);
            return false;
        }
    }

    private boolean isConsistentlyCancelled(PaymentId paymentId, PaymentCancelCode cancelCode) {
        if (cancelCode != PaymentCancelCode.ALREADY_CANCELLED) {
            return false;
        }
        try {
            return paymentCancellationExecutor.isPaymentCancelledInNewTx(paymentId);
        } catch (RuntimeException e) {
            log.error("결제 상태 확인 실패 — paymentId={}", paymentId.value(), e);
            return false;
        }
    }

    private static String pgCancelConfirmation(boolean recovered) {
        return recovered ? "PG 조회로 취소 확인" : "PG 취소 성공";
    }
}
