package com.tastyhouse.domain.review.event;

import java.time.LocalDateTime;

import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.domain.shop.vo.ShopId;

public record ReviewRatingAffectedEvent(
    ReviewId reviewId,
    ShopId shopId,
    LocalDateTime occurredAt
) {
}
