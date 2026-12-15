package com.tastyhouse.infrastructure.jpa.phoneverification.persistence;

import java.util.Objects;
import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.phoneverification.model.SmsVerification;
import com.tastyhouse.domain.phoneverification.model.SmsVerificationStatus;
import com.tastyhouse.application.phoneverification.port.out.write.SmsVerificationLoadPort;
import com.tastyhouse.application.phoneverification.port.out.write.SmsVerificationSavePort;

import static com.tastyhouse.infrastructure.jpa.phoneverification.persistence.QSmsVerificationJpaEntity.smsVerificationJpaEntity;

@Repository
class SmsVerificationPersistenceAdapter implements SmsVerificationLoadPort, SmsVerificationSavePort {

    private final SmsVerificationJpaRepository jpaRepository;
    private final JPAQueryFactory queryFactory;

    public SmsVerificationPersistenceAdapter(SmsVerificationJpaRepository jpaRepository, JPAQueryFactory queryFactory) {
        this.jpaRepository = jpaRepository;
        this.queryFactory = queryFactory;
    }

    @Override
    public SmsVerification save(SmsVerification smsVerification) {
        if (smsVerification.getId() == null) {
            SmsVerificationJpaEntity saved = jpaRepository.save(SmsVerificationMapper.toEntity(smsVerification));
            return SmsVerificationMapper.toDomain(saved);
        }

        SmsVerificationJpaEntity entity = jpaRepository.findById(smsVerification.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 SMS 인증입니다: " + smsVerification.getId()));
        SmsVerificationMapper.applyChanges(entity, smsVerification);
        return SmsVerificationMapper.toDomain(entity);
    }

    @Override
    public Optional<SmsVerification> findLatestPendingByPhoneNumberForUpdate(String phoneNumber, SmsVerificationStatus status) {
        String statusName = status == null ? null : status.name();
        Long id = queryFactory
            .select(smsVerificationJpaEntity.id)
            .from(smsVerificationJpaEntity)
            .where(
                smsVerificationJpaEntity.phoneNumber.value.eq(phoneNumber),
                smsVerificationJpaEntity.status.eq(statusName)
            )
            .orderBy(smsVerificationJpaEntity.createdAt.desc())
            .limit(1)
            .fetchOne();
        if (id == null) {
            return Optional.empty();
        }
        SmsVerificationJpaEntity entity = queryFactory
            .selectFrom(smsVerificationJpaEntity)
            .where(smsVerificationJpaEntity.id.eq(id))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        if (entity == null || !Objects.equals(entity.getStatus(), statusName)) {
            return Optional.empty();
        }
        return Optional.of(SmsVerificationMapper.toDomain(entity));
    }

    @Override
    public void expireAllPendingByPhoneNumber(String phoneNumber) {
        queryFactory
            .update(smsVerificationJpaEntity)
            .set(smsVerificationJpaEntity.status, SmsVerificationStatus.EXPIRED.name())
            .where(
                smsVerificationJpaEntity.phoneNumber.value.eq(phoneNumber),
                smsVerificationJpaEntity.status.eq(SmsVerificationStatus.PENDING.name())
            )
            .execute();
    }
}
