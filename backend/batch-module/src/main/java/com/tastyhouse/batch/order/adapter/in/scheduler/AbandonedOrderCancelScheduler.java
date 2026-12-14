package com.tastyhouse.batch.order.adapter.in.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tastyhouse.application.order.port.in.CancelAbandonedOrdersUseCase;

@Component
class AbandonedOrderCancelScheduler {

    private static final Logger log = LoggerFactory.getLogger(AbandonedOrderCancelScheduler.class);

    private final CancelAbandonedOrdersUseCase cancelAbandonedOrdersUseCase;

    public AbandonedOrderCancelScheduler(
        CancelAbandonedOrdersUseCase cancelAbandonedOrdersUseCase
    ) {
        this.cancelAbandonedOrdersUseCase = cancelAbandonedOrdersUseCase;
    }

    @Scheduled(cron = "${order.abandoned-cancel.cron:0 */10 * * * *}")
    public void cancelAbandonedOrders() {
        log.debug("=== 미결제 주문 자동 취소 스케줄러 시작 ===");

        try {
            cancelAbandonedOrdersUseCase.cancelAbandonedOrders();
            log.debug("=== 미결제 주문 자동 취소 스케줄러 완료 ===");
        } catch (Exception e) {
            log.error("미결제 주문 자동 취소 중 오류 발생", e);
        }
    }
}
