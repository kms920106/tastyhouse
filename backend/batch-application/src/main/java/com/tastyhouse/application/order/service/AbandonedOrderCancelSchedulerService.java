package com.tastyhouse.application.order.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.application.order.port.in.CancelAbandonedOrderUseCase;
import com.tastyhouse.application.order.port.in.CancelAbandonedOrdersUseCase;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;

@Service
class AbandonedOrderCancelSchedulerService implements CancelAbandonedOrdersUseCase {

    private static final Logger log = LoggerFactory.getLogger(AbandonedOrderCancelSchedulerService.class);

    private static final int ABANDON_MINUTES = 60;

    private static final int BATCH_LIMIT = 100;

    private final OrderLoadPort orderLoadPort;
    private final CancelAbandonedOrderUseCase cancelAbandonedOrderUseCase;

    public AbandonedOrderCancelSchedulerService(
        OrderLoadPort orderLoadPort,
        CancelAbandonedOrderUseCase cancelAbandonedOrderUseCase
    ) {
        this.orderLoadPort = orderLoadPort;
        this.cancelAbandonedOrderUseCase = cancelAbandonedOrderUseCase;
    }

    @Override
    public void cancelAbandonedOrders() {
        LocalDateTime createdBefore = LocalDateTime.now().minusMinutes(ABANDON_MINUTES);
        List<OrderId> orderIds = orderLoadPort.findAllAbandonedPendingIds(createdBefore, BATCH_LIMIT);
        if (orderIds.isEmpty()) {
            log.debug("미결제 주문 자동 취소 대상 없음: createdBefore={}", createdBefore);
            return;
        }

        int cancelled = 0;
        int skipped = 0;
        int failed = 0;
        for (OrderId orderId : orderIds) {
            try {
                if (cancelAbandonedOrderUseCase.cancelAbandonedOrder(orderId.value())) {
                    cancelled++;
                } else {
                    skipped++;
                }
            } catch (Exception e) {
                failed++;
                log.error("미결제 주문 자동 취소 실패: orderId={}", orderId.value(), e);
            }
        }

        log.info("미결제 주문 자동 취소 완료: createdBefore={}, 대상 {} 건, 취소 {} 건, 건너뜀 {} 건, 실패 {} 건",
            createdBefore, orderIds.size(), cancelled, skipped, failed);
    }
}
