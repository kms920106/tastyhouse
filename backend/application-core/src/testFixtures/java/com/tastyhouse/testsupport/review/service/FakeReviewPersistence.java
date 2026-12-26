package com.tastyhouse.testsupport.review.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.review.model.Review;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.application.review.port.out.write.ReviewLoadPort;
import com.tastyhouse.application.review.port.out.write.ReviewSavePort;

public class FakeReviewPersistence implements ReviewLoadPort, ReviewSavePort {

    private final Map<Long, Review> reviews = new HashMap<>();
    private final List<Long> lockedIds = new ArrayList<>();
    private long sequence = 0L;

    @Override
    public Optional<Review> findById(ReviewId reviewId) {
        return Optional.ofNullable(reviews.get(reviewId.value()));
    }

    @Override
    public Optional<Review> findByIdForUpdate(ReviewId reviewId) {
        lockedIds.add(reviewId.value());
        return findById(reviewId);
    }

    @Override
    public Optional<Review> findByIdAndMemberId(ReviewId reviewId, MemberId memberId) {
        return findById(reviewId).filter(review -> review.getMemberId().equals(memberId));
    }

    @Override
    public Optional<Review> findByIdAndMemberIdForUpdate(ReviewId reviewId, MemberId memberId) {
        lockedIds.add(reviewId.value());
        return findByIdAndMemberId(reviewId, memberId);
    }

    public List<Long> lockedIds() {
        return List.copyOf(lockedIds);
    }

    @Override
    public boolean existsByOrderIdAndProductId(OrderId orderId, ProductId productId) {
        return reviews.values().stream().anyMatch(review ->
            Objects.equals(review.getOrderId(), orderId) && review.getProductId().equals(productId));
    }

    @Override
    public Review save(Review review) {
        if (review.getId() != null) {
            reviews.put(review.getId(), review);
            return review;
        }

        Review persisted = Review.reconstitute(
            ++sequence,
            review.getShopId(),
            review.getProductId(),
            review.getMemberId(),
            review.getContent(),
            review.getTotalRating(),
            review.getTasteRating(),
            review.getAmountRating(),
            review.getPriceRating(),
            review.getAtmosphereRating(),
            review.getKindnessRating(),
            review.getHygieneRating(),
            review.isWillRevisit(),
            review.getOrderId(),
            review.isHidden(),
            review.isOwnerOnly(),
            review.getDeliveryRating(),
            review.getDeliveryComment(),
            null
        );
        reviews.put(persisted.getId(), persisted);
        return persisted;
    }

    @Override
    public void deleteById(ReviewId reviewId) {
        reviews.remove(reviewId.value());
    }
}
