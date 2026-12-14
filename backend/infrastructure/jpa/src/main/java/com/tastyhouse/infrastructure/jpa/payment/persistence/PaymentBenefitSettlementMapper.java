package com.tastyhouse.infrastructure.jpa.payment.persistence;

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;

final class PaymentBenefitSettlementMapper {

    private PaymentBenefitSettlementMapper() {
    }

    static PaymentBenefitSettlement toDomain(PaymentBenefitSettlementJpaEntity entity) {
        return PaymentBenefitSettlement.reconstitute(
            entity.getId(),
            entity.getPaymentId() == null ? null : PaymentId.of(entity.getPaymentId()),
            entity.getSettlementType() == null ? null : PaymentBenefitSettlementType.valueOf(entity.getSettlementType()),
            entity.getStatus() == null ? null : PaymentBenefitSettlementStatus.valueOf(entity.getStatus()),
            entity.getMemberId() == null ? null : MemberId.of(entity.getMemberId()),
            entity.getMemberCouponId() == null ? null : MemberCouponId.of(entity.getMemberCouponId()),
            entity.getUsedPoint() == null ? 0 : entity.getUsedPoint(),
            entity.getEarnedPoint() == null ? 0 : entity.getEarnedPoint(),
            entity.getSettledAt(),
            entity.getCreatedAt()
        );
    }

    static PaymentBenefitSettlementJpaEntity toEntity(PaymentBenefitSettlement settlement) {
        return PaymentBenefitSettlementJpaEntity.create(
            settlement.getPaymentId() == null ? null : settlement.getPaymentId().value(),
            settlement.getSettlementType() == null ? null : settlement.getSettlementType().name(),
            settlement.getStatus() == null ? null : settlement.getStatus().name(),
            settlement.getMemberId() == null ? null : settlement.getMemberId().value(),
            settlement.getMemberCouponId() == null ? null : settlement.getMemberCouponId().value(),
            settlement.getUsedPoint(),
            settlement.getEarnedPoint(),
            settlement.getSettledAt()
        );
    }

    static void applyChanges(PaymentBenefitSettlementJpaEntity entity, PaymentBenefitSettlement settlement) {
        entity.applyChanges(
            settlement.getStatus() == null ? null : settlement.getStatus().name(),
            settlement.getSettledAt()
        );
    }
}
