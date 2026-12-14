package com.tastyhouse.infrastructure.jpa.coupon.persistence;

import java.time.LocalDateTime;
import java.util.Optional;

import com.querydsl.core.types.Predicate;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.coupon.model.Coupon;
import com.tastyhouse.domain.coupon.vo.CouponId;

import static com.tastyhouse.infrastructure.jpa.coupon.persistence.QCouponJpaEntity.couponJpaEntity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CouponPersistenceAdapterTest {

    private static final LocalDateTime USE_START_AT = LocalDateTime.of(2026, 1, 1, 0, 0);

    private final JPAQueryFactory queryFactory = mock(JPAQueryFactory.class);
    private final CouponJpaRepository couponJpaRepository = mock(CouponJpaRepository.class);
    private final JPAQuery<CouponJpaEntity> entityQuery = mock();

    private final CouponPersistenceAdapter adapter = new CouponPersistenceAdapter(queryFactory, couponJpaRepository);

    @BeforeEach
    void setUp() {
        when(queryFactory.selectFrom(couponJpaEntity)).thenReturn(entityQuery);
        when(entityQuery.where(any(Predicate.class))).thenReturn(entityQuery);
    }

    @Test
    @DisplayName("삭제 포함 조회는 삭제 조건 없이 PK로 읽어 삭제된 원장도 도메인으로 돌려준다")
    void findByIdIncludingDeleted_returnsDeletedCoupon() {
        when(entityQuery.fetchOne()).thenReturn(deletedEntity());

        Optional<Coupon> found = adapter.findByIdIncludingDeleted(CouponId.of(3L));

        assertThat(found).hasValueSatisfying(coupon -> {
            assertThat(coupon.isDeleted()).isTrue();
            assertThat(coupon.getUseStartAt()).isEqualTo(USE_START_AT);
            assertThat(coupon.getName()).isEqualTo("삭제쿠폰");
        });
        verify(entityQuery).where(couponJpaEntity.id.eq(3L));
        verifyNoInteractions(couponJpaRepository);
    }

    @Test
    @DisplayName("삭제 포함 조회 결과가 없으면 빈 Optional을 돌려준다")
    void findByIdIncludingDeleted_returnsEmptyWhenAbsent() {
        when(entityQuery.fetchOne()).thenReturn(null);

        assertThat(adapter.findByIdIncludingDeleted(CouponId.of(3L))).isEmpty();
    }

    private static CouponJpaEntity deletedEntity() {
        return CouponJpaEntity.create(
            "삭제쿠폰", "설명", "AMOUNT", 1000, null, 0, null,
            USE_START_AT, USE_START_AT.plusDays(30), USE_START_AT, USE_START_AT.plusDays(30),
            true, true
        );
    }
}
