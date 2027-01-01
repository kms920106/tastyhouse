package com.tastyhouse.application.shop.listener;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.tastyhouse.domain.review.event.ReviewRatingAffectedEvent;
import com.tastyhouse.application.shop.port.out.write.ShopRatingSavePort;

@Component
class ShopReviewRatingEventListener {

    private final ShopRatingSavePort shopRatingSavePort;

    public ShopReviewRatingEventListener(ShopRatingSavePort shopRatingSavePort) {
        this.shopRatingSavePort = shopRatingSavePort;
    }

    @Async
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReviewRatingAffected(ReviewRatingAffectedEvent event) {
        shopRatingSavePort.syncRating(event.shopId());
    }
}
