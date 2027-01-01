package com.tastyhouse.application.shop.listener;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.review.event.ReviewRatingAffectedEvent;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.out.write.ShopRatingSavePort;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class ShopReviewRatingEventListenerTest {

    private final ShopRatingSavePort shopRatingSavePort = mock(ShopRatingSavePort.class);

    private final ShopReviewRatingEventListener listener = new ShopReviewRatingEventListener(shopRatingSavePort);

    @Test
    @DisplayName("평점에 영향을 주는 리뷰 이벤트를 받으면 그 가게의 평점만 다시 계산한다")
    void syncsRatingOfEventShop() {
        listener.onReviewRatingAffected(new ReviewRatingAffectedEvent(
            ReviewId.of(901L), ShopId.of(902L), LocalDateTime.of(2026, 12, 30, 15, 0)
        ));

        verify(shopRatingSavePort).syncRating(ShopId.of(902L));
        verifyNoMoreInteractions(shopRatingSavePort);
    }
}
