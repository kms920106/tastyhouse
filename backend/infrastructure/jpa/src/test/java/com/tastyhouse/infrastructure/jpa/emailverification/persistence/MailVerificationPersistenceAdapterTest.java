package com.tastyhouse.infrastructure.jpa.emailverification.persistence;

import com.querydsl.core.types.OrderSpecifier;
import com.querydsl.core.types.Predicate;
import com.querydsl.jpa.impl.JPAQuery;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.emailverification.model.MailVerificationStatus;

import static com.tastyhouse.infrastructure.jpa.emailverification.persistence.QMailVerificationJpaEntity.mailVerificationJpaEntity;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MailVerificationPersistenceAdapterTest {

    private final MailVerificationJpaRepository jpaRepository = mock(MailVerificationJpaRepository.class);
    private final JPAQueryFactory queryFactory = mock(JPAQueryFactory.class);
    private final JPAQuery<Long> idQuery = mock();
    private final JPAQuery<MailVerificationJpaEntity> entityQuery = mock();

    private final MailVerificationPersistenceAdapter adapter = new MailVerificationPersistenceAdapter(jpaRepository, queryFactory);

    @BeforeEach
    void setUp() {
        when(queryFactory.select(mailVerificationJpaEntity.id)).thenReturn(idQuery);
        when(idQuery.from(mailVerificationJpaEntity)).thenReturn(idQuery);
        when(idQuery.where(any(Predicate[].class))).thenReturn(idQuery);
        when(idQuery.orderBy(any(OrderSpecifier.class))).thenReturn(idQuery);
        when(idQuery.limit(anyLong())).thenReturn(idQuery);
        when(queryFactory.selectFrom(mailVerificationJpaEntity)).thenReturn(entityQuery);
        when(entityQuery.where(any(Predicate.class))).thenReturn(entityQuery);
        when(entityQuery.setLockMode(any(LockModeType.class))).thenReturn(entityQuery);
    }

    @Test
    @DisplayName("잠금 조회는 최신 PENDING 행의 id를 잠금 없이 찾은 뒤 그 PK 행만 PESSIMISTIC_WRITE로 잠가 읽는다")
    void locksLatestPendingRowByPrimaryKey() {
        when(idQuery.fetchOne()).thenReturn(200L);
        when(entityQuery.fetchOne()).thenReturn(null);

        adapter.findLatestPendingByEmailForUpdate("user@example.com", MailVerificationStatus.PENDING);

        var ordered = inOrder(idQuery, entityQuery);
        ordered.verify(idQuery).fetchOne();
        ordered.verify(entityQuery).setLockMode(LockModeType.PESSIMISTIC_WRITE);
        ordered.verify(entityQuery).fetchOne();
        verify(idQuery).where(mailVerificationJpaEntity.email.eq("user@example.com"), mailVerificationJpaEntity.status.eq("PENDING"));
        verify(idQuery).orderBy(mailVerificationJpaEntity.createdAt.desc());
        verify(idQuery).limit(1L);
        verify(idQuery, never()).setLockMode(any(LockModeType.class));
        verify(entityQuery).where(mailVerificationJpaEntity.id.eq(200L));
    }

    @Test
    @DisplayName("PENDING 인증이 없으면 잠금 조회 없이 빈 Optional을 돌려준다")
    void returnsEmptyWithoutLockingWhenAbsent() {
        when(idQuery.fetchOne()).thenReturn(null);

        assertThat(adapter.findLatestPendingByEmailForUpdate("user@example.com", MailVerificationStatus.PENDING)).isEmpty();
        verify(queryFactory, never()).selectFrom(mailVerificationJpaEntity);
    }

    @Test
    @DisplayName("잠금을 기다리는 사이 상태가 바뀐 행이면 빈 Optional을 돌려준다")
    void returnsEmptyWhenStatusChangedAfterLock() {
        when(idQuery.fetchOne()).thenReturn(200L);
        MailVerificationJpaEntity locked = mock(MailVerificationJpaEntity.class);
        when(locked.getStatus()).thenReturn("EXPIRED");
        when(entityQuery.fetchOne()).thenReturn(locked);

        assertThat(adapter.findLatestPendingByEmailForUpdate("user@example.com", MailVerificationStatus.PENDING)).isEmpty();
    }
}
