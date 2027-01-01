package com.tastyhouse.application.review.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.review.event.ReviewRatingAffectedEvent;
import com.tastyhouse.domain.review.model.Review;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.review.port.in.ReviewHiddenChangeCommand;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.testsupport.review.service.FakeDomainEventPublisher;
import com.tastyhouse.testsupport.review.service.FakeReviewPersistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewHiddenChangeServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(11L);

    private FakeReviewPersistence reviewPersistence;
    private FakeDomainEventPublisher domainEventPublisher;
    private ReviewHiddenChangeService service;

    @BeforeEach
    void setUp() {
        reviewPersistence = new FakeReviewPersistence();
        domainEventPublisher = new FakeDomainEventPublisher();
        service = new ReviewHiddenChangeService(reviewPersistence, reviewPersistence, domainEventPublisher);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("리뷰를 숨기거나 다시 노출하면 그 가게의 평점 재계산 이벤트를 발행한다")
    void publishesRatingAffectedEvent(boolean hidden) {
        ReviewId reviewId = saveReview(!hidden);

        service.changeReviewHidden(new ReviewHiddenChangeCommand(reviewId.value(), hidden));

        assertThat(reviewPersistence.findById(reviewId).orElseThrow().isHidden()).isEqualTo(hidden);
        assertThat(domainEventPublisher.publishedEvents()).singleElement()
            .isInstanceOfSatisfying(ReviewRatingAffectedEvent.class, event -> {
                assertThat(event.reviewId()).isEqualTo(reviewId);
                assertThat(event.shopId()).isEqualTo(SHOP_ID);
            });
    }

    @Test
    @DisplayName("없는 리뷰면 거절하고 이벤트를 발행하지 않는다")
    void doesNotPublishWhenReviewIsMissing() {
        assertThatThrownBy(() -> service.changeReviewHidden(new ReviewHiddenChangeCommand(999L, true)))
            .isInstanceOf(ResourceNotFoundException.class);

        assertThat(domainEventPublisher.publishedEvents()).isEmpty();
    }

    private ReviewId saveReview(boolean hidden) {
        Review review = Review.of(
            SHOP_ID, ProductId.of(12L), MemberId.of(13L), "숨김 대상 리뷰",
            4.0, 4.0, 4.0, 4.0, null, null, null, false, null, false, null, null
        );
        if (hidden) {
            review.hide();
        }
        return reviewPersistence.save(review).getReviewId();
    }
}
