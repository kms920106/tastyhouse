package com.tastyhouse.application.review.service;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.review.event.ReviewRatingAffectedEvent;
import com.tastyhouse.domain.review.model.Review;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.testsupport.review.service.FakeDomainEventPublisher;
import com.tastyhouse.testsupport.review.service.FakeReviewImageSavePort;
import com.tastyhouse.testsupport.review.service.FakeReviewLikePersistence;
import com.tastyhouse.testsupport.review.service.FakeReviewPersistence;
import com.tastyhouse.testsupport.review.service.FakeReviewTagSavePort;
import com.tastyhouse.testsupport.review.service.FakeTagPersistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReviewLifecycleServiceTest {

    private FakeReviewPersistence reviewPersistence;
    private FakeDomainEventPublisher domainEventPublisher;
    private ReviewLifecycleService reviewLifecycleService;

    @BeforeEach
    void setUp() {
        reviewPersistence = new FakeReviewPersistence();
        domainEventPublisher = new FakeDomainEventPublisher();
        FakeReviewLikePersistence fakeReviewLikePersistence = new FakeReviewLikePersistence();
        FakeTagPersistence fakeTagPersistence = new FakeTagPersistence();
        reviewLifecycleService = new ReviewLifecycleService(
            reviewPersistence,
            reviewPersistence,
            new FakeReviewImageSavePort(),
            new FakeReviewTagSavePort(),
            fakeReviewLikePersistence,
            fakeReviewLikePersistence,
            fakeTagPersistence,
            fakeTagPersistence,
            domainEventPublisher
        );
    }

    @Test
    @DisplayName("같은 주문·같은 상품에 리뷰가 없으면 등록에 성공한다")
    void register_succeedsWhenNoDuplicateForOrderAndProduct() {
        var registration = reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), OrderId.of(10L),
            5, 5, 5, "맛있어요", List.of(), List.of(), false, null, null
        );

        assertThat(registration.review().getId()).isNotNull();
        assertThat(registration.review().getOrderId()).isEqualTo(OrderId.of(10L));
    }

    @Test
    @DisplayName("같은 주문·같은 상품에 이미 리뷰가 있으면 REVIEW_ALREADY_EXISTS로 등록을 차단한다")
    void register_blocksDuplicateForSameOrderAndProduct() {
        reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), OrderId.of(10L),
            5, 5, 5, "맛있어요", List.of(), List.of(), false, null, null
        );

        assertThatThrownBy(() -> reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), OrderId.of(10L),
            4, 4, 4, "중복 작성 테스트", List.of(), List.of(), true, null, null
        ))
            .isInstanceOf(BusinessException.class)
            .satisfies(e -> assertThat(((BusinessException) e).getErrorCode())
                .isEqualTo(ApplicationErrorCode.REVIEW_ALREADY_EXISTS));
    }

    @Test
    @DisplayName("사장님만보기(ownerOnly)로 작성했어도 같은 주문·상품 중복은 동일하게 차단된다")
    void register_blocksDuplicateEvenWhenExistingReviewIsOwnerOnly() {
        reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), OrderId.of(157L),
            5, 5, 5, "맛있어요", List.of(), List.of(), true, null, null
        );

        assertThatThrownBy(() -> reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), OrderId.of(157L),
            5, 5, 5, "중복 작성 테스트", List.of(), List.of(), true, null, null
        )).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("다른 상품이면 같은 주문이어도 중복으로 판정하지 않는다")
    void register_allowsDifferentProductUnderSameOrder() {
        reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), OrderId.of(10L),
            5, 5, 5, "맛있어요", List.of(), List.of(), false, null, null
        );

        var registration = reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(99L), MemberId.of(3L), OrderId.of(10L),
            5, 5, 5, "다른 상품 리뷰", List.of(), List.of(), false, null, null
        );

        assertThat(registration.review().getProductId()).isEqualTo(ProductId.of(99L));
    }

    @Test
    @DisplayName("orderId가 없으면(주문 인증 없는 등록) 중복 검사를 생략한다")
    void register_skipsDuplicateCheckWhenOrderIdIsNull() {
        Review firstReview = reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), null,
            5, 5, 5, "맛있어요", List.of(), List.of(), false, null, null
        ).review();
        assertThat(firstReview.getOrderId()).isNull();

        var secondRegistration = reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), null,
            4, 4, 4, "또 작성", List.of(), List.of(), false, null, null
        );

        assertThat(secondRegistration.review().getId()).isNotEqualTo(firstReview.getId());
    }

    @Test
    @DisplayName("수정은 리뷰를 잠가서 읽고, 관리자가 숨긴 상태를 유지한 채 내용만 바꾼다")
    void modify_locksReviewAndKeepsHidden() {
        Review review = reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), null,
            5, 5, 5, "맛있어요", List.of(), List.of(), false, null, null
        ).review();
        review.hide();
        reviewPersistence.save(review);

        Review modified = reviewLifecycleService.modify(
            review.getReviewId(), MemberId.of(3L), 4, 4, 4, "고친 내용", List.of(), List.of(), null, null
        ).review();

        assertThat(reviewPersistence.lockedIds()).containsExactly(review.getId());
        assertThat(modified.getContent()).isEqualTo("고친 내용");
        assertThat(modified.isHidden()).isTrue();
    }

    @Test
    @DisplayName("리뷰를 등록하면 그 가게의 평점 재계산 이벤트를 발행한다")
    void register_publishesRatingAffected() {
        Review review = registerReview();

        assertRatingAffected(review);
    }

    @Test
    @DisplayName("리뷰를 수정하면 그 가게의 평점 재계산 이벤트를 발행한다")
    void modify_publishesRatingAffected() {
        Review review = registerReview();
        int publishedBefore = ratingAffectedEvents().size();

        reviewLifecycleService.modify(
            review.getReviewId(), MemberId.of(3L), 1, 1, 1, "고친 내용", List.of(), List.of(), null, null
        );

        assertThat(ratingAffectedEvents()).hasSize(publishedBefore + 1);
        assertRatingAffected(review);
    }

    @Test
    @DisplayName("작성자가 리뷰를 삭제하면 그 가게의 평점 재계산 이벤트를 발행한다")
    void removeOwnedBy_publishesRatingAffected() {
        Review review = registerReview();
        int publishedBefore = ratingAffectedEvents().size();

        reviewLifecycleService.removeOwnedBy(review.getReviewId(), MemberId.of(3L), ProductId.of(2L));

        assertThat(ratingAffectedEvents()).hasSize(publishedBefore + 1);
        assertRatingAffected(review);
    }

    @Test
    @DisplayName("관리자가 리뷰를 삭제하면 그 가게의 평점 재계산 이벤트를 발행한다")
    void remove_publishesRatingAffected() {
        Review review = registerReview();
        int publishedBefore = ratingAffectedEvents().size();

        reviewLifecycleService.remove(review.getReviewId());

        assertThat(ratingAffectedEvents()).hasSize(publishedBefore + 1);
        assertRatingAffected(review);
    }

    private Review registerReview() {
        return reviewLifecycleService.register(
            ShopId.of(1L), ProductId.of(2L), MemberId.of(3L), null,
            5, 5, 5, "맛있어요", List.of(), List.of(), false, null, null
        ).review();
    }

    private void assertRatingAffected(Review review) {
        ReviewRatingAffectedEvent event = ratingAffectedEvents().getLast();
        assertThat(event.reviewId()).isEqualTo(review.getReviewId());
        assertThat(event.shopId()).isEqualTo(ShopId.of(1L));
    }

    private List<ReviewRatingAffectedEvent> ratingAffectedEvents() {
        return domainEventPublisher.publishedEvents().stream()
            .filter(ReviewRatingAffectedEvent.class::isInstance)
            .map(ReviewRatingAffectedEvent.class::cast)
            .toList();
    }
}
