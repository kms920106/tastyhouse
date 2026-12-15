package com.tastyhouse.infrastructure.jpa.phoneverification.persistence;

import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Predicate;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.phoneverification.model.SmsVerificationStatus;

import static com.tastyhouse.infrastructure.jpa.phoneverification.persistence.QSmsVerificationJpaEntity.smsVerificationJpaEntity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SmsVerificationPersistenceAdapterTest {

    private final SmsVerificationJpaRepository jpaRepository = mock(SmsVerificationJpaRepository.class);
    private final JPAQueryFactory queryFactory = mock(JPAQueryFactory.class);
    private final JPAQuery<Long> idQuery = mock();
    private final JPAQuery<SmsVerificationJpaEntity> entityQuery = mock();

    private final SmsVerificationPersistenceAdapter adapter = new SmsVerificationPersistenceAdapter(jpaRepository, queryFactory);

    @BeforeEach
    void setUp() {
        when(queryFactory.select(smsVerificationJpaEntity.id)).thenReturn(idQuery);
        when(idQuery.from(smsVerificationJpaEntity)).thenReturn(idQuery);
        when(idQuery.where(any(Predicate[].class))).thenReturn(idQuery);
        when(idQuery.orderBy(any(OrderSpecifier.class))).thenReturn(idQuery);
        when(idQuery.limit(anyLong())).thenReturn(idQuery);
        when(queryFactory.selectFrom(smsVerificationJpaEntity)).thenReturn(entityQuery);
        when(entityQuery.where(any(Predicate.class))).thenReturn(entityQuery);
        when(entityQuery.setLockMode(any(LockModeType.class))).thenReturn(entityQuery);
    }

    @Test
    @DisplayName("잠금 조회는 최신 PENDING 행의 id를 잠금 없이 찾은 뒤 그 PK 행만 PESSIMISTIC_WRITE로 잠가 읽는다")
    void locksLatestPendingRowByPrimaryKey() {
        when(idQuery.fetchOne()).thenReturn(200L);
        when(entityQuery.fetchOne()).thenReturn(null);

        adapter.findLatestPendingByPhoneNumberForUpdate("01012345678", SmsVerificationStatus.PENDING);

        var ordered = inOrder(idQuery, entityQuery);
        ordered.verify(idQuery).fetchOne();
        ordered.verify(entityQuery).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        ordered.verify(entityQuery).fetchOne();
        verify(idQuery).where(smsVerificationJpaEntity.phoneNumber.value.eq("01012345678"), smsVerificationJpaEntity.status.eq("PENDING"));
        verify(idQuery).orderBy(smsVerificationJpaEntity.createdAt.desc());
        verify(idQuery).limit(1L);
        verify(idQuery, never()).setLockMode(any(LockModeType.class));
        verify(entityQuery).where(smsVerificationJpaEntity.id.eq(200L));
    }

    @Test
    @DisplayName("PENDING 인증이 없으면 잠금 조회 없이 빈 Optional을 돌려준다")
    void returnsEmptyWithoutLockingWhenAbsent() {
        when(idQuery.fetchOne()).thenReturn(null);

        assertThat(adapter.findLatestPendingByPhoneNumberForUpdate("01012345678", SmsVerificationStatus.PENDING)).isEmpty();
        verify(queryFactory, never()).selectFrom(smsVerificationJpaEntity);
    }

    @Test
    @DisplayName("잠금을 기다리는 사이 상태가 바뀐 행이면 빈 Optional을 돌려준다")
    void returnsEmptyWhenStatusChangedAfterLock() {
        when(idQuery.fetchOne()).thenReturn(200L);
        SmsVerificationJpaEntity locked = mock(SmsVerificationJpaEntity.class);
        when(locked.getStatus()).thenReturn("EXPIRED");
        when(entityQuery.fetchOne()).thenReturn(locked);

        assertThat(adapter.findLatestPendingByPhoneNumberForUpdate("01012345678", SmsVerificationStatus.PENDING)).isEmpty();
    }
}
