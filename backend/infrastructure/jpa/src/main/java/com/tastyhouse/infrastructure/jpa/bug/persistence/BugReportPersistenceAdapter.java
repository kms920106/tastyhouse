package com.tastyhouse.infrastructure.jpa.bug.persistence;

import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.bug.model.BugReport;
import com.tastyhouse.domain.bug.vo.BugReportId;
import com.tastyhouse.application.bug.port.out.write.BugReportLoadPort;
import com.tastyhouse.application.bug.port.out.write.BugReportSavePort;

import static com.tastyhouse.infrastructure.jpa.bug.persistence.QBugReportJpaEntity.bugReportJpaEntity;

@Repository
class BugReportPersistenceAdapter implements BugReportLoadPort, BugReportSavePort {

    private final JPAQueryFactory queryFactory;
    private final BugReportJpaRepository bugReportJpaRepository;

    public BugReportPersistenceAdapter(JPAQueryFactory queryFactory, BugReportJpaRepository bugReportJpaRepository) {
        this.queryFactory = queryFactory;
        this.bugReportJpaRepository = bugReportJpaRepository;
    }

    @Override
    public Optional<BugReport> findByIdForUpdate(BugReportId bugReportId) {
        BugReportJpaEntity entity = queryFactory
            .selectFrom(bugReportJpaEntity)
            .where(bugReportJpaEntity.id.eq(bugReportId.value()))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        return Optional.ofNullable(entity).map(BugReportMapper::toDomain);
    }

    @Override
    public BugReport save(BugReport bugReport) {
        if (bugReport.getId() == null) {
            BugReportJpaEntity saved = bugReportJpaRepository.save(BugReportMapper.toEntity(bugReport));
            return BugReportMapper.toDomain(saved);
        }

        BugReportJpaEntity entity = bugReportJpaRepository.findById(bugReport.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 버그 신고입니다: " + bugReport.getId()));
        BugReportMapper.applyChanges(entity, bugReport);
        return BugReportMapper.toDomain(entity);
    }
}
