package com.tastyhouse.batch.shoprating.adapter.in.scheduler;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.tastyhouse.application.shoprating.port.in.RecalculateShopRatingsUseCase;

@Component
class ShopRatingScheduler {

    private static final Logger log = LoggerFactory.getLogger(ShopRatingScheduler.class);

    private final RecalculateShopRatingsUseCase recalculateShopRatingsUseCase;

    public ShopRatingScheduler(RecalculateShopRatingsUseCase recalculateShopRatingsUseCase) {
        this.recalculateShopRatingsUseCase = recalculateShopRatingsUseCase;
    }

    @Scheduled(cron = "0 30 4 * * *")
    public void recalculateShopRatings() {
        log.info("=== 가게 평점 재계산 스케줄러 시작 ===");

        try {
            recalculateShopRatingsUseCase.recalculateShopRatings();
            log.info("=== 가게 평점 재계산 스케줄러 완료 ===");
        } catch (Exception e) {
            log.error("가게 평점 재계산 중 오류 발생", e);
        }
    }
}
