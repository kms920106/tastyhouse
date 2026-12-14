package com.tastyhouse.infrastructure.jpa.payment.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementSavePort;

import static com.tastyhouse.infrastructure.jpa.payment.persistence.QPaymentBenefitSettlementJpaEntity.paymentBenefitSettlementJpaEntity;

@Repository
class PaymentBenefitSettlementPersistenceAdapter implements PaymentBenefitSettlementLoadPort, PaymentBenefitSettlementSavePort {

    private final JPAQueryFactory queryFactory;
    private final PaymentBenefitSettlementJpaRepository paymentBenefitSettlementJpaRepository;

    public PaymentBenefitSettlementPersistenceAdapter(
        JPAQueryFactory queryFactory,
        PaymentBenefitSettlementJpaRepository paymentBenefitSettlementJpaRepository
    ) {
        this.queryFactory = queryFactory;
        this.paymentBenefitSettlementJpaRepository = paymentBenefitSettlementJpaRepository;
    }

    @Override
    public Optional<PaymentBenefitSettlement> findByPaymentIdAndTypeForUpdate(
        PaymentId paymentId, PaymentBenefitSettlementType type
    ) {
        PaymentBenefitSettlementJpaEntity entity = queryFactory
            .selectFrom(paymentBenefitSettlementJpaEntity)
            .where(
                paymentBenefitSettlementJpaEntity.paymentId.eq(paymentId.value()),
                paymentBenefitSettlementJpaEntity.settlementType.eq(type.name())
            )
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        return Optional.ofNullable(entity).map(PaymentBenefitSettlementMapper::toDomain);
    }

    @Override
    public Optional<PaymentBenefitSettlementStatus> findStatus(PaymentId paymentId, PaymentBenefitSettlementType type) {
        String status = queryFactory
            .select(paymentBenefitSettlementJpaEntity.status)
            .from(paymentBenefitSettlementJpaEntity)
            .where(
                paymentBenefitSettlementJpaEntity.paymentId.eq(paymentId.value()),
                paymentBenefitSettlementJpaEntity.settlementType.eq(type.name())
            )
            .fetchOne();
        return Optional.ofNullable(status).map(PaymentBenefitSettlementStatus::valueOf);
    }

    @Override
    public List<PaymentBenefitSettlement> findAllRetryDue(
        PaymentBenefitSettlementStatus status, LocalDateTime createdBefore, LocalDateTime dueAt, int limit
    ) {
        return queryFactory
            .selectFrom(paymentBenefitSettlementJpaEntity)
            .where(
                paymentBenefitSettlementJpaEntity.status.eq(status.name()),
                paymentBenefitSettlementJpaEntity.createdAt.lt(createdBefore),
                paymentBenefitSettlementJpaEntity.retryNextAt.isNull()
                    .or(paymentBenefitSettlementJpaEntity.retryNextAt.loe(dueAt))
            )
            .orderBy(paymentBenefitSettlementJpaEntity.createdAt.asc(), paymentBenefitSettlementJpaEntity.id.asc())
            .limit(limit)
            .fetch()
            .stream()
            .map(PaymentBenefitSettlementMapper::toDomain)
            .toList();
    }

    @Override
    public int findRetryAttemptCount(Long settlementId) {
        Integer attemptCount = queryFactory
            .select(paymentBenefitSettlementJpaEntity.retryAttemptCount)
            .from(paymentBenefitSettlementJpaEntity)
            .where(paymentBenefitSettlementJpaEntity.id.eq(settlementId))
            .fetchOne();
        return attemptCount == null ? 0 : attemptCount;
    }

    @Override
    public PaymentBenefitSettlement save(PaymentBenefitSettlement settlement) {
        if (settlement.getId() == null) {
            PaymentBenefitSettlementJpaEntity saved =
                paymentBenefitSettlementJpaRepository.save(PaymentBenefitSettlementMapper.toEntity(settlement));
            return PaymentBenefitSettlementMapper.toDomain(saved);
        }

        PaymentBenefitSettlementJpaEntity entity = paymentBenefitSettlementJpaRepository.findById(settlement.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 결제 혜택 정산입니다: " + settlement.getId()));
        PaymentBenefitSettlementMapper.applyChanges(entity, settlement);
        return PaymentBenefitSettlementMapper.toDomain(entity);
    }

    @Override
    public boolean saveRetryScheduleIfDue(
        Long settlementId, int expectedAttemptCount, LocalDateTime dueAt, LocalDateTime nextAttemptAt
    ) {
        long updated = queryFactory
            .update(paymentBenefitSettlementJpaEntity)
            .set(paymentBenefitSettlementJpaEntity.retryAttemptCount, expectedAttemptCount + 1)
            .set(paymentBenefitSettlementJpaEntity.retryNextAt, nextAttemptAt)
            .where(
                paymentBenefitSettlementJpaEntity.id.eq(settlementId),
                paymentBenefitSettlementJpaEntity.retryAttemptCount.eq(expectedAttemptCount),
                paymentBenefitSettlementJpaEntity.retryNextAt.isNull()
                    .or(paymentBenefitSettlementJpaEntity.retryNextAt.loe(dueAt)),
                paymentBenefitSettlementJpaEntity.status.eq(PaymentBenefitSettlementStatus.PENDING.name())
            )
            .execute();
        return updated == 1;
    }
}
