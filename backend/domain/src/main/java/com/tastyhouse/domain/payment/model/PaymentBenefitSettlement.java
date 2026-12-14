package com.tastyhouse.domain.payment.model;

import java.time.LocalDateTime;

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.vo.PaymentId;

public class PaymentBenefitSettlement {

    private final Long id;
    private final PaymentId paymentId;
    private final PaymentBenefitSettlementType settlementType;
    private PaymentBenefitSettlementStatus status;
    private final MemberId memberId;
    private final MemberCouponId memberCouponId;
    private final int usedPoint;
    private final int earnedPoint;
    private LocalDateTime settledAt;
    private final LocalDateTime createdAt;

    private PaymentBenefitSettlement(
        Long id,
        PaymentId paymentId,
        PaymentBenefitSettlementType settlementType,
        PaymentBenefitSettlementStatus status,
        MemberId memberId,
        MemberCouponId memberCouponId,
        int usedPoint,
        int earnedPoint,
        LocalDateTime settledAt,
        LocalDateTime createdAt
    ) {
        this.id = id;
        this.paymentId = paymentId;
        this.settlementType = settlementType;
        this.status = status;
        this.memberId = memberId;
        this.memberCouponId = memberCouponId;
        this.usedPoint = usedPoint;
        this.earnedPoint = earnedPoint;
        this.settledAt = settledAt;
        this.createdAt = createdAt;
    }

    public static PaymentBenefitSettlement createCancellation(
        PaymentId paymentId,
        MemberId memberId,
        MemberCouponId memberCouponId,
        int usedPoint,
        int earnedPoint
    ) {
        return new PaymentBenefitSettlement(
            null,
            paymentId,
            PaymentBenefitSettlementType.CANCELLATION,
            PaymentBenefitSettlementStatus.PENDING,
            memberId,
            memberCouponId,
            usedPoint,
            earnedPoint,
            null,
            null
        );
    }

    public static PaymentBenefitSettlement createOnSiteEarn(PaymentId paymentId, MemberId memberId, int earnedPoint) {
        return new PaymentBenefitSettlement(
            null,
            paymentId,
            PaymentBenefitSettlementType.ON_SITE_EARN,
            PaymentBenefitSettlementStatus.PENDING,
            memberId,
            null,
            0,
            earnedPoint,
            null,
            null
        );
    }

    public static PaymentBenefitSettlement reconstitute(
        Long id,
        PaymentId paymentId,
        PaymentBenefitSettlementType settlementType,
        PaymentBenefitSettlementStatus status,
        MemberId memberId,
        MemberCouponId memberCouponId,
        int usedPoint,
        int earnedPoint,
        LocalDateTime settledAt,
        LocalDateTime createdAt
    ) {
        return new PaymentBenefitSettlement(
            id, paymentId, settlementType, status, memberId, memberCouponId, usedPoint, earnedPoint, settledAt, createdAt
        );
    }

    public void complete(LocalDateTime now) {
        requirePending();
        this.status = PaymentBenefitSettlementStatus.COMPLETED;
        this.settledAt = now;
    }

    public void voidEarn(LocalDateTime now) {
        requirePending();
        if (this.settlementType != PaymentBenefitSettlementType.ON_SITE_EARN) {
            throw new DomainException(DomainErrorCode.PAYMENT_BENEFIT_SETTLEMENT_NOT_PENDING);
        }
        this.status = PaymentBenefitSettlementStatus.VOIDED;
        this.settledAt = now;
    }

    public boolean isPending() {
        return this.status == PaymentBenefitSettlementStatus.PENDING;
    }

    private void requirePending() {
        if (!isPending()) {
            throw new DomainException(DomainErrorCode.PAYMENT_BENEFIT_SETTLEMENT_NOT_PENDING);
        }
    }

    public Long getId() {
        return this.id;
    }

    public PaymentId getPaymentId() {
        return this.paymentId;
    }

    public PaymentBenefitSettlementType getSettlementType() {
        return this.settlementType;
    }

    public PaymentBenefitSettlementStatus getStatus() {
        return this.status;
    }

    public MemberId getMemberId() {
        return this.memberId;
    }

    public MemberCouponId getMemberCouponId() {
        return this.memberCouponId;
    }

    public int getUsedPoint() {
        return this.usedPoint;
    }

    public int getEarnedPoint() {
        return this.earnedPoint;
    }

    public LocalDateTime getSettledAt() {
        return this.settledAt;
    }

    public LocalDateTime getCreatedAt() {
        return this.createdAt;
    }
}
