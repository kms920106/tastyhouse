package com.tastyhouse.infrastructure.jpa.review.persistence;

import java.util.Optional;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.review.model.Review;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.application.review.port.out.write.ReviewLoadPort;
import com.tastyhouse.application.review.port.out.write.ReviewSavePort;

import static com.tastyhouse.infrastructure.jpa.review.persistence.QReviewJpaEntity.reviewJpaEntity;

@Repository
class ReviewPersistenceAdapter implements ReviewLoadPort, ReviewSavePort {

    private final JPAQueryFactory queryFactory;
    private final ReviewJpaRepository reviewJpaRepository;

    public ReviewPersistenceAdapter(JPAQueryFactory queryFactory, ReviewJpaRepository reviewJpaRepository) {
        this.queryFactory = queryFactory;
        this.reviewJpaRepository = reviewJpaRepository;
    }

    @Override
    public Optional<Review> findById(ReviewId reviewId) {
        return reviewJpaRepository.findById(reviewId.value()).map(ReviewMapper::toDomain);
    }

    @Override
    public Optional<Review> findByIdForUpdate(ReviewId reviewId) {
        ReviewJpaEntity entity = queryFactory
            .selectFrom(reviewJpaEntity)
            .where(reviewJpaEntity.id.eq(reviewId.value()))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        return Optional.ofNullable(entity).map(ReviewMapper::toDomain);
    }

    @Override
    public Optional<Review> findByIdAndMemberId(ReviewId reviewId, MemberId memberId) {
        ReviewJpaEntity entity = queryFactory
            .selectFrom(reviewJpaEntity)
            .where(
                reviewJpaEntity.id.eq(reviewId.value()),
                reviewJpaEntity.memberId.eq(memberId.value())
            )
            .fetchOne();
        return Optional.ofNullable(entity).map(ReviewMapper::toDomain);
    }

    @Override
    public Optional<Review> findByIdAndMemberIdForUpdate(ReviewId reviewId, MemberId memberId) {
        ReviewJpaEntity entity = queryFactory
            .selectFrom(reviewJpaEntity)
            .where(
                reviewJpaEntity.id.eq(reviewId.value()),
                reviewJpaEntity.memberId.eq(memberId.value())
            )
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        return Optional.ofNullable(entity).map(ReviewMapper::toDomain);
    }

    @Override
    public boolean existsByOrderIdAndProductId(OrderId orderId, ProductId productId) {
        return queryFactory
            .selectOne()
            .from(reviewJpaEntity)
            .where(
                reviewJpaEntity.orderId.eq(orderId.value()),
                reviewJpaEntity.productId.eq(productId.value())
            )
            .fetchFirst() != null;
    }

    @Override
    public Review save(Review review) {
        if (review.getId() == null) {
            ReviewJpaEntity saved = reviewJpaRepository.save(ReviewMapper.toEntity(review));
            return ReviewMapper.toDomain(saved);
        }

        ReviewJpaEntity entity = reviewJpaRepository.findById(review.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 리뷰입니다: " + review.getId()));
        ReviewMapper.applyChanges(entity, review);
        return ReviewMapper.toDomain(entity);
    }

    @Override
    public void deleteById(ReviewId reviewId) {
        reviewJpaRepository.deleteById(reviewId.value());
    }
}
