package com.tastyhouse.infrastructure.jpa.payment.persistence;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.tastyhouse.infrastructure.jpa.shared.persistence.BaseEntity;

@Entity
@Table(name = "PAYMENT_BENEFIT_SETTLEMENT")
class PaymentBenefitSettlementJpaEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_id", nullable = false)
    private Long paymentId;

    @Column(name = "settlement_type", nullable = false, length = 30, columnDefinition = "VARCHAR(30)")
    private String settlementType;

    @Column(name = "status", nullable = false, length = 20, columnDefinition = "VARCHAR(20)")
    private String status;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "member_coupon_id")
    private Long memberCouponId;

    @Column(name = "used_point", nullable = false)
    private Integer usedPoint;

    @Column(name = "earned_point", nullable = false)
    private Integer earnedPoint;

    @Column(name = "settled_at")
    private LocalDateTime settledAt;

    @Column(name = "retry_attempt_count", nullable = false, insertable = false, updatable = false)
    private Integer retryAttemptCount;

    @Column(name = "retry_next_at", insertable = false, updatable = false)
    private LocalDateTime retryNextAt;

    protected PaymentBenefitSettlementJpaEntity() {
    }

    private PaymentBenefitSettlementJpaEntity(
        Long paymentId,
        String settlementType,
        String status,
        Long memberId,
        Long memberCouponId,
        Integer usedPoint,
        Integer earnedPoint,
        LocalDateTime settledAt
    ) {
        this.paymentId = paymentId;
        this.settlementType = settlementType;
        this.status = status;
        this.memberId = memberId;
        this.memberCouponId = memberCouponId;
        this.usedPoint = usedPoint;
        this.earnedPoint = earnedPoint;
        this.settledAt = settledAt;
    }

    static PaymentBenefitSettlementJpaEntity create(
        Long paymentId,
        String settlementType,
        String status,
        Long memberId,
        Long memberCouponId,
        Integer usedPoint,
        Integer earnedPoint,
        LocalDateTime settledAt
    ) {
        return new PaymentBenefitSettlementJpaEntity(
            paymentId, settlementType, status, memberId, memberCouponId, usedPoint, earnedPoint, settledAt
        );
    }

    void applyChanges(String status, LocalDateTime settledAt) {
        this.status = status;
        this.settledAt = settledAt;
    }

    public Long getId() {
        return this.id;
    }

    public Long getPaymentId() {
        return this.paymentId;
    }

    public String getSettlementType() {
        return this.settlementType;
    }

    public String getStatus() {
        return this.status;
    }

    public Long getMemberId() {
        return this.memberId;
    }

    public Long getMemberCouponId() {
        return this.memberCouponId;
    }

    public Integer getUsedPoint() {
        return this.usedPoint;
    }

    public Integer getEarnedPoint() {
        return this.earnedPoint;
    }

    public LocalDateTime getSettledAt() {
        return this.settledAt;
    }

    public Integer getRetryAttemptCount() {
        return this.retryAttemptCount;
    }

    public LocalDateTime getRetryNextAt() {
        return this.retryNextAt;
    }
}
