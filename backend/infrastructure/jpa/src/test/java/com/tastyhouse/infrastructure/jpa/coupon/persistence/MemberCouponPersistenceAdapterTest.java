package com.tastyhouse.infrastructure.jpa.coupon.persistence;

import java.time.LocalDateTime;

import com.querydsl.core.types.Predicate;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.tastyhouse.domain.coupon.model.MemberCoupon;
import com.tastyhouse.domain.coupon.vo.CouponId;
import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

import static com.tastyhouse.infrastructure.jpa.coupon.persistence.QMemberCouponJpaEntity.memberCouponJpaEntity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MemberCouponPersistenceAdapterTest {

    private final JPAQueryFactory queryFactory = mock(JPAQueryFactory.class);
    private final MemberCouponJpaRepository memberCouponJpaRepository = mock(MemberCouponJpaRepository.class);
    private final JPAQuery<MemberCouponJpaEntity> entityQuery = mock();

    private final MemberCouponPersistenceAdapter adapter =
        new MemberCouponPersistenceAdapter(memberCouponJpaRepository, queryFactory);

    @BeforeEach
    void setUp() {
        when(queryFactory.selectFrom(memberCouponJpaEntity)).thenReturn(entityQuery);
        when(entityQuery.where(any(Predicate.class))).thenReturn(entityQuery);
        when(entityQuery.setLockMode(any(LockModeType.class))).thenReturn(entityQuery);
    }

    @Test
    @DisplayName("회원 쿠폰 잠금 조회는 PK 행을 PESSIMISTIC_WRITE로 잠가 읽는다")
    void locksMemberCouponRowByPrimaryKey() {
        when(entityQuery.fetchOne()).thenReturn(null);

        adapter.findByIdForUpdate(MemberCouponId.of(31L));

        var ordered = inOrder(entityQuery);
        ordered.verify(entityQuery).where(memberCouponJpaEntity.id.eq(31L));
        ordered.verify(entityQuery).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        ordered.verify(entityQuery).fetchOne();
        verifyNoInteractions(memberCouponJpaRepository);
    }

    @Test
    @DisplayName("잠금 조회 결과가 없으면 빈 Optional을 돌려준다")
    void returnsEmptyWhenAbsent() {
        when(entityQuery.fetchOne()).thenReturn(null);

        assertThat(adapter.findByIdForUpdate(MemberCouponId.of(31L))).isEmpty();
        verify(entityQuery).setLockMode(LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    @DisplayName("새 회원 쿠폰 insert의 유니크 제약 위반은 포트 예외 UniqueConstraintConflictException으로 번역되고 원인 예외가 보존된다")
    void translatesUniqueViolationOnInsert() {
        DataIntegrityViolationException cause = new DataIntegrityViolationException("uk_member_coupon");
        when(memberCouponJpaRepository.save(any())).thenThrow(cause);

        MemberCoupon newMemberCoupon = MemberCoupon.of(
            MemberId.of(7L), CouponId.of(3L), false, null, LocalDateTime.now().plusDays(7));

        assertThatThrownBy(() -> adapter.save(newMemberCoupon))
            .isInstanceOf(UniqueConstraintConflictException.class)
            .hasCause(cause);
    }
}
