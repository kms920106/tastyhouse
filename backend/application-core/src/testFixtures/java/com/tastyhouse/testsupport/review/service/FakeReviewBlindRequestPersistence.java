package com.tastyhouse.testsupport.review.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.tastyhouse.domain.review.model.ReviewBlindRequest;
import com.tastyhouse.domain.review.model.ReviewBlindStatus;
import com.tastyhouse.domain.review.vo.ReviewBlindRequestId;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.application.review.port.out.write.ReviewBlindRequestLoadPort;
import com.tastyhouse.application.review.port.out.write.ReviewBlindRequestSavePort;

public class FakeReviewBlindRequestPersistence implements ReviewBlindRequestLoadPort, ReviewBlindRequestSavePort {

    private final Map<Long, ReviewBlindRequest> requests = new HashMap<>();
    private final List<Long> lockedIds = new ArrayList<>();
    private long sequence = 0L;

    @Override
    public Optional<ReviewBlindRequest> findById(ReviewBlindRequestId reviewBlindRequestId) {
        return Optional.ofNullable(requests.get(reviewBlindRequestId.value()));
    }

    @Override
    public Optional<ReviewBlindRequest> findByIdForUpdate(ReviewBlindRequestId reviewBlindRequestId) {
        lockedIds.add(reviewBlindRequestId.value());
        return findById(reviewBlindRequestId);
    }

    @Override
    public boolean existsByReviewIdAndStatus(ReviewId reviewId, ReviewBlindStatus status) {
        return requests.values().stream().anyMatch(request ->
            request.getReviewId().equals(reviewId) && request.getStatus() == status);
    }

    @Override
    public boolean existsTerminatedByReviewId(ReviewId reviewId) {
        return requests.values().stream().anyMatch(request ->
            request.getReviewId().equals(reviewId) && request.getStatus().isTerminated());
    }

    @Override
    public List<ReviewBlindRequest> findExpirableBlinds(LocalDateTime now) {
        return requests.values().stream()
            .filter(request -> request.getStatus() == ReviewBlindStatus.APPROVED)
            .filter(request -> request.getBlindUntil() != null && !request.getBlindUntil().isAfter(now))
            .sorted(Comparator.comparing(ReviewBlindRequest::getBlindUntil))
            .toList();
    }

    @Override
    public Optional<ReviewBlindRequest> findApprovedByReviewId(ReviewId reviewId) {
        return requests.values().stream()
            .filter(request -> request.getReviewId().equals(reviewId))
            .filter(request -> request.getStatus() == ReviewBlindStatus.APPROVED)
            .max(Comparator.comparing(ReviewBlindRequest::getId));
    }

    @Override
    public Optional<ReviewBlindRequest> findApprovedByReviewIdForUpdate(ReviewId reviewId) {
        Optional<ReviewBlindRequest> approved = findApprovedByReviewId(reviewId);
        approved.ifPresent(request -> lockedIds.add(request.getId()));
        return approved;
    }

    public List<Long> lockedIds() {
        return List.copyOf(lockedIds);
    }

    @Override
    public ReviewBlindRequest save(ReviewBlindRequest reviewBlindRequest) {
        if (reviewBlindRequest.getId() != null) {
            requests.put(reviewBlindRequest.getId(), reviewBlindRequest);
            return reviewBlindRequest;
        }

        ReviewBlindRequest persisted = ReviewBlindRequest.reconstitute(
            ++sequence,
            reviewBlindRequest.getReviewId(),
            reviewBlindRequest.getShopId(),
            reviewBlindRequest.getCeoId(),
            reviewBlindRequest.getReason(),
            reviewBlindRequest.getDetailReason(),
            reviewBlindRequest.getStatus(),
            reviewBlindRequest.getRejectReason(),
            reviewBlindRequest.getBlindUntil(),
            null
        );
        requests.put(persisted.getId(), persisted);
        return persisted;
    }
}
