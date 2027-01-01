package com.tastyhouse.application.shoprating.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.application.shop.port.out.write.ShopRatingSavePort;
import com.tastyhouse.application.shoprating.port.in.RecalculateShopRatingsUseCase;

@Service
class ShopRatingRecalculationSchedulerService implements RecalculateShopRatingsUseCase {

    private final ShopRatingSavePort shopRatingSavePort;

    public ShopRatingRecalculationSchedulerService(ShopRatingSavePort shopRatingSavePort) {
        this.shopRatingSavePort = shopRatingSavePort;
    }

    @Override
    @Transactional
    public void recalculateShopRatings() {
        shopRatingSavePort.syncAllRatings();
    }
}
