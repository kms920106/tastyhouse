package com.tastyhouse.infrastructure.jpa.order.persistence;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.PaymentMethod;
import com.tastyhouse.domain.payment.model.PaymentStatus;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;
import com.tastyhouse.application.order.port.out.write.OrderSavePort;
import com.tastyhouse.infrastructure.jpa.payment.persistence.QPaymentJpaEntity;

import static com.tastyhouse.infrastructure.jpa.order.persistence.QOrderJpaEntity.orderJpaEntity;

@Repository
class OrderPersistenceAdapter implements OrderLoadPort, OrderSavePort {

    private final JPAQueryFactory queryFactory;
    private final OrderJpaRepository orderJpaRepository;

    public OrderPersistenceAdapter(JPAQueryFactory queryFactory, OrderJpaRepository orderJpaRepository) {
        this.queryFactory = queryFactory;
        this.orderJpaRepository = orderJpaRepository;
    }

    @Override
    public Optional<Order> findByIdIncludingDeleted(OrderId orderId) {
        return orderJpaRepository.findById(orderId.value()).map(OrderMapper::toDomain);
    }

    @Override
    public Optional<Order> findByIdIncludingDeletedForUpdate(OrderId orderId) {
        OrderJpaEntity entity = queryFactory
            .selectFrom(orderJpaEntity)
            .where(orderJpaEntity.id.eq(orderId.value()))
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .fetchOne();
        return Optional.ofNullable(entity).map(OrderMapper::toDomain);
    }

    @Override
    public List<OrderId> findAllAbandonedPendingIds(LocalDateTime createdBefore, int limit) {
        QPaymentJpaEntity payment = QPaymentJpaEntity.paymentJpaEntity;
        List<String> onSiteMethods = PaymentMethod.onSiteMethods().stream().map(PaymentMethod::name).toList();

        BooleanExpression noPayment = payment.id.isNull();
        BooleanExpression pendingWithoutPgAttempt = payment.paymentStatus.eq(PaymentStatus.PENDING.name())
            .and(payment.pgProvider.isNull())
            .and(payment.paymentMethod.notIn(onSiteMethods));
        BooleanExpression failed = payment.paymentStatus.eq(PaymentStatus.FAILED.name());

        return queryFactory
            .select(orderJpaEntity.id)
            .from(orderJpaEntity)
            .leftJoin(payment).on(payment.orderId.eq(orderJpaEntity.id))
            .where(
                orderJpaEntity.orderStatus.eq(OrderStatus.PENDING.name()),
                orderJpaEntity.createdAt.lt(createdBefore),
                noPayment.or(pendingWithoutPgAttempt).or(failed)
            )
            .orderBy(orderJpaEntity.createdAt.asc(), orderJpaEntity.id.asc())
            .limit(limit)
            .fetch()
            .stream()
            .map(OrderId::of)
            .toList();
    }

    @Override
    public boolean existsInProgressByMemberId(MemberId memberId) {
        List<String> inProgressStatuses = List.of(
            OrderStatus.PENDING.name(), OrderStatus.CONFIRMED.name(), OrderStatus.PREPARING.name()
        );
        return queryFactory
            .selectOne()
            .from(orderJpaEntity)
            .where(
                orderJpaEntity.memberId.eq(memberId.value()),
                orderJpaEntity.orderStatus.in(inProgressStatuses)
            )
            .fetchFirst() != null;
    }

    @Override
    public Order save(Order order) {
        if (order.getId() == null) {
            OrderJpaEntity saved = orderJpaRepository.save(OrderMapper.toEntity(order));
            return OrderMapper.toDomain(saved);
        }

        OrderJpaEntity entity = orderJpaRepository.findById(order.getId())
            .orElseThrow(() -> new IllegalStateException("존재하지 않는 주문입니다: " + order.getId()));
        OrderMapper.applyChanges(entity, order);
        return OrderMapper.toDomain(entity);
    }
}
