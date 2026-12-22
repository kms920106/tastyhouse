package com.tastyhouse.application.order.port.out.write;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.vo.OrderId;

public interface OrderLoadPort {

    Optional<Order> findByIdIncludingDeleted(OrderId orderId);

    Optional<Order> findByIdIncludingDeletedForUpdate(OrderId orderId);

    List<OrderId> findAllAbandonedPendingIds(LocalDateTime createdBefore, int limit);

    boolean existsInProgressByMemberId(MemberId memberId);
}
