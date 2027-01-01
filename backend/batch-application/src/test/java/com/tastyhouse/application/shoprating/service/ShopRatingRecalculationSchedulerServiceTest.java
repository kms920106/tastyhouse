package com.tastyhouse.application.shoprating.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.application.shop.port.out.write.ShopRatingSavePort;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class ShopRatingRecalculationSchedulerServiceTest {

    private final ShopRatingSavePort shopRatingSavePort = mock(ShopRatingSavePort.class);

    private final ShopRatingRecalculationSchedulerService service =
        new ShopRatingRecalculationSchedulerService(shopRatingSavePort);

    @Test
    @DisplayName("모든 가게의 평점을 한 번에 다시 계산한다")
    void recalculatesAllShops() {
        service.recalculateShopRatings();

        verify(shopRatingSavePort).syncAllRatings();
        verifyNoMoreInteractions(shopRatingSavePort);
    }
}
