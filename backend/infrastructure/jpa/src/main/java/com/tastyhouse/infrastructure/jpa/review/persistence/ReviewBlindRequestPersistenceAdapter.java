package com.tastyhouse.infrastructure.jpa.review.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.review.model.ReviewBlindRequest;
import com.tastyhouse.domain.review.model.ReviewBlindStatus;
import com.tastyhouse.domain.review.vo.ReviewBlindRequestId;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.application.review.port.out.write.ReviewBlindRequestLoadPort;
import com.tastyhouse.application.review.port.out.write.ReviewBlindRequestSavePort;

import static com.tastyhouse.infrastructure.jpa.review.persistence.QReviewBlindRequestJpaEntity.reviewBlindRequestJpaEntity;

@Repository
class ReviewBlindRequestPersistenceAdapter implements ReviewBlindRequestLoadPort, ReviewBlindRequestSavePort {

    private static final List<String> TERMINATED_STATUSES = ReviewBlindStatus.terminatedStatuses().stream()
        .map(ReviewBlindStatus::name)
        .toList();

    private final JPAQueryFactory queryFactory;
    private final ReviewBlindRequestJpaRepository reviewBlindRequestJpaRepository;

    public ReviewBlindRequestPersistenceAdapter(JPAQueryFactory queryFactory, ReviewBlindRequestJpaRepository reviewBlindRequestJpaRepository) {
        this.queryFactory = queryFactory;
        this.reviewBlindRequestJpaRepository = reviewBlindRequestJpaRepository;
    }

    @Override
    public Optional<ReviewBlindRequest> findById(ReviewBlindRequestId reviewBlindRequestId) {
        return reviewBlindRequestJpaRepository.findById(reviewBlindRequestId.value())
            .map(ReviewBlindRequestMapper::toDomain);
    }

    @Override
    public Optional<ReviewBlindRequest> findByIdForUpdate(ReviewBlindRequestId reviewBlindRequestId) {
        ReviewBlindRequestJpaEntity entity = queryFactory
            .selectFrom(reviewBlindRequestJpaEntity)
            .where(reviewBlindRequestJpaEntity.id.eq(reviewBlindRequestId.value()))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        return Optional.ofNullable(entity).map(ReviewBlindRequestMapper::toDomain);
    }

    @Override
    public boolean existsByReviewIdAndStatus(ReviewId reviewId, ReviewBlindStatus status) {
        return queryFactory
            .selectOne()
            .from(reviewBlindRequestJpaEntity)
            .where(
                reviewBlindRequestJpaEntity.reviewId.eq(reviewId.value()),
                reviewBlindRequestJpaEntity.status.eq(status.name())
            )
            .fetchFirst() != null;
    }

    @Override
    public boolean existsTerminatedByReviewId(ReviewId reviewId) {
        return queryFactory
            .selectOne()
            .from(reviewBlindRequestJpaEntity)
            .where(
                reviewBlindRequestJpaEntity.reviewId.eq(reviewId.value()),
                reviewBlindRequestJpaEntity.status.in(TERMINATED_STATUSES)
            )
            .fetchFirst() != null;
    }

    @Override
    public List<ReviewBlindRequest> findExpirableBlinds(LocalDateTime now) {
        return queryFactory
            .selectFrom(reviewBlindRequestJpaEntity)
            .where(
                reviewBlindRequestJpaEntity.status.eq(ReviewBlindStatus.APPROVED.name()),
                reviewBlindRequestJpaEntity.blindUntil.isNotNull(),
                reviewBlindRequestJpaEntity.blindUntil.loe(now)
            )
            .orderBy(reviewBlindRequestJpaEntity.blindUntil.asc())
            .fetch()
            .stream()
            .map(ReviewBlindRequestMapper::toDomain)
            .toList();
    }

    @Override
    public Optional<ReviewBlindRequest> findApprovedByReviewId(ReviewId reviewId) {
        ReviewBlindRequestJpaEntity entity = queryFactory
            .selectFrom(reviewBlindRequestJpaEntity)
            .where(
                reviewBlindRequestJpaEntity.reviewId.eq(reviewId.value()),
                reviewBlindRequestJpaEntity.status.eq(ReviewBlindStatus.APPROVED.name())
            )
            .orderBy(reviewBlindRequestJpaEntity.id.desc())
            .fetchFirst();
        return Optional.ofNullable(entity).map(ReviewBlindRequestMapper::toDomain);
    }

    @Override
    public Optional<ReviewBlindRequest> findApprovedByReviewIdForUpdate(ReviewId reviewId) {
        ReviewBlindRequestJpaEntity entity = queryFactory
            .selectFrom(reviewBlindRequestJpaEntity)
            .where(
                reviewBlindRequestJpaEntity.reviewId.eq(reviewId.value()),
                reviewBlindRequestJpaEntity.status.eq(ReviewBlindStatus.APPROVED.name())
            )
            .orderBy(reviewBlindRequestJpaEntity.id.desc())
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchFirst();
        return Optional.ofNullable(entity).map(ReviewBlindRequestMapper::toDomain);
    }

    @Override
    public ReviewBlindRequest save(ReviewBlindRequest reviewBlindRequest) {
        if (reviewBlindRequest.getId() == null) {
            ReviewBlindRequestJpaEntity saved =
                reviewBlindRequestJpaRepository.save(ReviewBlindRequestMapper.toEntity(reviewBlindRequest));
            return ReviewBlindRequestMapper.toDomain(saved);
        }

        ReviewBlindRequestJpaEntity entity = reviewBlindRequestJpaRepository.findById(reviewBlindRequest.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 리뷰 게시중단 요청입니다: " + reviewBlindRequest.getId()));
        ReviewBlindRequestMapper.applyChanges(entity, reviewBlindRequest);
        return ReviewBlindRequestMapper.toDomain(entity);
    }
}
