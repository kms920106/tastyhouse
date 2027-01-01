package com.tastyhouse.infrastructure.jpa.shop.persistence;

import com.querydsl.core.types.Expression;
import com.querydsl.core.types.dsl.Expressions;
import com.querydsl.jpa.JPAExpressions;
import com.querydsl.jpa.impl.JPAQueryFactory;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.out.write.ShopRatingSavePort;

import static com.tastyhouse.infrastructure.jpa.review.persistence.QReviewJpaEntity.reviewJpaEntity;
import static com.tastyhouse.infrastructure.jpa.shop.persistence.QShopJpaEntity.shopJpaEntity;

@Repository
class ShopRatingPersistenceAdapter implements ShopRatingSavePort {

    private static final String ROUND_TO_TENTH = "cast(round(cast({0} as BigDecimal(10, 4)), 1) as Double)";

    private final JPAQueryFactory queryFactory;

    public ShopRatingPersistenceAdapter(JPAQueryFactory queryFactory) {
        this.queryFactory = queryFactory;
    }

    @Override
    public void syncRating(ShopId shopId) {
        queryFactory
            .update(shopJpaEntity)
            .set(shopJpaEntity.rating, visibleReviewAverage())
            .where(shopJpaEntity.id.eq(shopId.value()))
            .execute();
    }

    @Override
    public void syncAllRatings() {
        queryFactory
            .update(shopJpaEntity)
            .set(shopJpaEntity.rating, visibleReviewAverage())
            .execute();
    }

    private static Expression<Double> visibleReviewAverage() {
        return JPAExpressions
            .select(Expressions.numberTemplate(Double.class, ROUND_TO_TENTH, reviewJpaEntity.totalRating.avg()))
            .from(reviewJpaEntity)
            .where(
                reviewJpaEntity.shopId.eq(shopJpaEntity.id),
                reviewJpaEntity.hidden.isFalse(),
                reviewJpaEntity.ownerOnly.isFalse()
            );
    }
}
