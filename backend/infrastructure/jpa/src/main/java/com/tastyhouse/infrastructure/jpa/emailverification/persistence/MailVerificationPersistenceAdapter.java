package com.tastyhouse.infrastructure.jpa.emailverification.persistence;

import java.util.Objects;
import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.emailverification.model.MailVerification;
import com.tastyhouse.domain.emailverification.model.MailVerificationStatus;
import com.tastyhouse.application.emailverification.port.out.write.MailVerificationLoadPort;
import com.tastyhouse.application.emailverification.port.out.write.MailVerificationSavePort;

import static com.tastyhouse.infrastructure.jpa.emailverification.persistence.QMailVerificationJpaEntity.mailVerificationJpaEntity;

@Repository
class MailVerificationPersistenceAdapter implements MailVerificationLoadPort, MailVerificationSavePort {

    private final MailVerificationJpaRepository jpaRepository;
    private final JPAQueryFactory queryFactory;

    public MailVerificationPersistenceAdapter(MailVerificationJpaRepository jpaRepository, JPAQueryFactory queryFactory) {
        this.jpaRepository = jpaRepository;
        this.queryFactory = queryFactory;
    }

    @Override
    public MailVerification save(MailVerification mailVerification) {
        if (mailVerification.getId() == null) {
            MailVerificationJpaEntity saved = jpaRepository.save(MailVerificationMapper.toEntity(mailVerification));
            return MailVerificationMapper.toDomain(saved);
        }

        MailVerificationJpaEntity entity = jpaRepository.findById(mailVerification.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 메일 인증입니다: " + mailVerification.getId()));
        MailVerificationMapper.applyChanges(entity, mailVerification);
        return MailVerificationMapper.toDomain(entity);
    }

    @Override
    public Optional<MailVerification> findLatestPendingByEmailForUpdate(String email, MailVerificationStatus status) {
        String statusName = status == null ? null : status.name();
        Long id = queryFactory
            .select(mailVerificationJpaEntity.id)
            .from(mailVerificationJpaEntity)
            .where(
                mailVerificationJpaEntity.email.eq(email),
                mailVerificationJpaEntity.status.eq(statusName)
            )
            .orderBy(mailVerificationJpaEntity.createdAt.desc())
            .limit(1)
            .fetchOne();
        if (id == null) {
            return Optional.empty();
        }
        MailVerificationJpaEntity entity = queryFactory
            .selectFrom(mailVerificationJpaEntity)
            .where(mailVerificationJpaEntity.id.eq(id))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        if (entity == null || !Objects.equals(entity.getStatus(), statusName)) {
            return Optional.empty();
        }
        return Optional.of(MailVerificationMapper.toDomain(entity));
    }

    @Override
    public void expireAllPendingByEmail(String email) {
        queryFactory
            .update(mailVerificationJpaEntity)
            .set(mailVerificationJpaEntity.status, MailVerificationStatus.EXPIRED.name())
            .where(
                mailVerificationJpaEntity.email.eq(email),
                mailVerificationJpaEntity.status.eq(MailVerificationStatus.PENDING.name())
            )
            .execute();
    }
}
