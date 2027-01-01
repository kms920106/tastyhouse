package com.tastyhouse.application.review.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.review.event.ReviewBlindApprovedEvent;
import com.tastyhouse.domain.review.event.ReviewRatingAffectedEvent;
import com.tastyhouse.domain.review.model.Review;
import com.tastyhouse.domain.review.model.ReviewBlindReason;
import com.tastyhouse.domain.review.model.ReviewBlindRequest;
import com.tastyhouse.domain.review.model.ReviewBlindRequestAttachment;
import com.tastyhouse.domain.review.model.ReviewBlindStatus;
import com.tastyhouse.domain.review.vo.ReviewBlindRequestId;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.domain.shop.model.ShopRequestStatus;
import com.tastyhouse.domain.shop.model.ShopRequestType;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.review.port.out.write.ReviewBlindRequestAttachmentSavePort;
import com.tastyhouse.application.review.port.out.write.ReviewBlindRequestLoadPort;
import com.tastyhouse.application.review.port.out.write.ReviewBlindRequestSavePort;
import com.tastyhouse.application.review.port.out.write.ReviewLoadPort;
import com.tastyhouse.application.review.port.out.write.ReviewSavePort;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.service.ShopRequestIndexRecorder;

@Service
public class ReviewBlindRequestService {

    private final ReviewBlindRequestLoadPort reviewBlindRequestLoadPort;
    private final ReviewBlindRequestSavePort reviewBlindRequestSavePort;
    private final ReviewBlindRequestAttachmentSavePort reviewBlindRequestAttachmentSavePort;
    private final ReviewLoadPort reviewLoadPort;
    private final ReviewSavePort reviewSavePort;
    private final ReviewLifecycleService reviewLifecycleService;
    private final ShopRequestIndexRecorder shopRequestIndexRecorder;
    private final DomainEventPublisher domainEventPublisher;

    ReviewBlindRequestService(
        ReviewBlindRequestLoadPort reviewBlindRequestLoadPort,
        ReviewBlindRequestSavePort reviewBlindRequestSavePort,
        ReviewBlindRequestAttachmentSavePort reviewBlindRequestAttachmentSavePort,
        ReviewLoadPort reviewLoadPort,
        ReviewSavePort reviewSavePort,
        ReviewLifecycleService reviewLifecycleService,
        ShopRequestIndexRecorder shopRequestIndexRecorder,
        DomainEventPublisher domainEventPublisher
    ) {
        this.reviewBlindRequestLoadPort = reviewBlindRequestLoadPort;
        this.reviewBlindRequestSavePort = reviewBlindRequestSavePort;
        this.reviewBlindRequestAttachmentSavePort = reviewBlindRequestAttachmentSavePort;
        this.reviewLoadPort = reviewLoadPort;
        this.reviewSavePort = reviewSavePort;
        this.reviewLifecycleService = reviewLifecycleService;
        this.shopRequestIndexRecorder = shopRequestIndexRecorder;
        this.domainEventPublisher = domainEventPublisher;
    }

    public Long request(
        Long shopId,
        Long reviewId,
        Long ceoId,
        ReviewBlindReason reason,
        String detailReason,
        List<Long> attachmentFileIds
    ) {
        ReviewId targetReviewId = ReviewId.of(reviewId);
        loadReviewOfShop(targetReviewId, shopId);
        validateDetailReason(reason, detailReason);

        if (reviewBlindRequestLoadPort.existsByReviewIdAndStatus(targetReviewId, ReviewBlindStatus.PENDING)) {
            throw new ApplicationException(ApplicationErrorCode.REVIEW_BLIND_REQUEST_ALREADY_PENDING);
        }
        if (reviewBlindRequestLoadPort.existsTerminatedByReviewId(targetReviewId)) {
            throw new ApplicationException(ApplicationErrorCode.REVIEW_BLIND_REQUEST_ALREADY_USED);
        }

        ReviewBlindRequest saved = reviewBlindRequestSavePort.save(
            ReviewBlindRequest.of(targetReviewId, ShopId.of(shopId), CeoId.of(ceoId), reason, detailReason)
        );

        saveAttachments(saved.getId(), attachmentFileIds);

        shopRequestIndexRecorder.record(
            ShopId.of(shopId),
            ShopRequestType.REVIEW_BLIND,
            saved.getId(),
            describe(reason, reviewId),
            null,
            ceoId
        );
        return saved.getId();
    }

    public void approve(Long requestId, LocalDateTime now) {
        ReviewBlindRequest request = loadRequestForUpdate(requestId);
        request.approve(now.plusDays(ReviewBlindRequest.BLIND_PERIOD_DAYS));
        request = reviewBlindRequestSavePort.save(request);

        Review review = reviewLoadPort.findByIdForUpdate(request.getReviewId())
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.REVIEW_NOT_FOUND));
        review.hide();
        reviewSavePort.save(review);

        domainEventPublisher.publish(ReviewBlindApprovedEvent.of(
            request.getReviewId(),
            review.getMemberId(),
            ReviewBlindRequestId.of(request.getId()),
            request.getBlindUntil(),
            now
        ));
        domainEventPublisher.publish(new ReviewRatingAffectedEvent(request.getReviewId(), review.getShopId(), now));

        shopRequestIndexRecorder.syncBlindRequestStatus(request.getId(), toShopRequestStatus(request.getStatus()), null);
    }

    public void reject(Long requestId, String rejectReason) {
        ReviewBlindRequest request = loadRequestForUpdate(requestId);
        request.reject(rejectReason);
        request = reviewBlindRequestSavePort.save(request);

        shopRequestIndexRecorder.syncBlindRequestStatus(request.getId(), toShopRequestStatus(request.getStatus()), rejectReason);
    }

    public void cancel(Long requestId, Long shopId) {
        ReviewBlindRequest request = loadRequestForUpdate(requestId);
        if (!request.getShopId().equals(ShopId.of(shopId))) {
            throw new ResourceNotFoundException(ApplicationErrorCode.REVIEW_BLIND_REQUEST_NOT_FOUND);
        }
        request.cancel();
        request = reviewBlindRequestSavePort.save(request);

        shopRequestIndexRecorder.syncCanceled(ShopRequestType.REVIEW_BLIND, request.getId());
    }

    public void consentToDelete(ReviewId reviewId, MemberId memberId) {
        Review review = loadOwnedReview(reviewId, memberId);

        ReviewBlindRequest request = reviewBlindRequestLoadPort.findApprovedByReviewIdForUpdate(reviewId)
            .orElseThrow(() -> new DomainException(DomainErrorCode.REVIEW_BLIND_REQUEST_NOT_APPROVED));

        request.deleteByConsent();
        request = reviewBlindRequestSavePort.save(request);

        reviewLifecycleService.removeOwnedBy(reviewId, memberId, review.getProductId());

        shopRequestIndexRecorder.syncBlindRequestStatus(request.getId(), toShopRequestStatus(request.getStatus()), null);
    }

    public void rejectDeletion(ReviewId reviewId, MemberId memberId) {
        loadOwnedReview(reviewId, memberId);

        reviewBlindRequestLoadPort.findApprovedByReviewId(reviewId)
            .orElseThrow(() -> new DomainException(DomainErrorCode.REVIEW_BLIND_REQUEST_NOT_APPROVED));
    }

    public void expire(Long requestId) {
        ReviewBlindRequest request = loadRequestForUpdate(requestId);
        request.expire();
        request = reviewBlindRequestSavePort.save(request);

        reviewLoadPort.findByIdForUpdate(request.getReviewId()).ifPresent(review -> {
            review.unhide();
            reviewSavePort.save(review);
            domainEventPublisher.publish(
                new ReviewRatingAffectedEvent(review.getReviewId(), review.getShopId(), LocalDateTime.now())
            );
        });

        shopRequestIndexRecorder.syncBlindRequestStatus(request.getId(), toShopRequestStatus(request.getStatus()), null);
    }

    public List<ReviewBlindRequest> findExpirableBlinds(LocalDateTime now) {
        return reviewBlindRequestLoadPort.findExpirableBlinds(now);
    }

    public static ShopRequestStatus toShopRequestStatus(ReviewBlindStatus status) {
        return switch (status) {
            case PENDING -> ShopRequestStatus.PENDING;
            case APPROVED -> ShopRequestStatus.APPROVED;
            case REJECTED -> ShopRequestStatus.REJECTED;
            case CANCELED -> ShopRequestStatus.CANCELED;
            case EXPIRED -> ShopRequestStatus.APPROVED;
            case DELETED -> ShopRequestStatus.APPROVED;
        };
    }

    private void saveAttachments(Long blindRequestId, List<Long> attachmentFileIds) {
        if (attachmentFileIds == null || attachmentFileIds.isEmpty()) {
            return;
        }

        ReviewBlindRequestId requestId = ReviewBlindRequestId.of(blindRequestId);
        List<ReviewBlindRequestAttachment> attachments = new ArrayList<>();
        for (int i = 0; i < attachmentFileIds.size(); i++) {
            attachments.add(ReviewBlindRequestAttachment.of(
                requestId,
                UploadedFileId.of(attachmentFileIds.get(i)),
                i + 1
            ));
        }
        reviewBlindRequestAttachmentSavePort.saveAll(attachments);
    }

    private void validateDetailReason(ReviewBlindReason reason, String detailReason) {
        if (reason == ReviewBlindReason.ETC && (detailReason == null || detailReason.isBlank())) {
            throw new ApplicationException(ApplicationErrorCode.REVIEW_BLIND_DETAIL_REASON_REQUIRED);
        }
    }

    private String describe(ReviewBlindReason reason, Long reviewId) {
        return ShopRequestType.REVIEW_BLIND.getDescription() + " - " + reason.getDescription()
            + "(리뷰 #" + reviewId + ")";
    }

    private ReviewBlindRequest loadRequestForUpdate(Long requestId) {
        return reviewBlindRequestLoadPort.findByIdForUpdate(ReviewBlindRequestId.of(requestId))
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.REVIEW_BLIND_REQUEST_NOT_FOUND));
    }

    private void loadReviewOfShop(ReviewId reviewId, Long shopId) {
        Review review = reviewLoadPort.findById(reviewId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.REVIEW_NOT_FOUND));
        if (!review.getShopId().equals(ShopId.of(shopId))) {
            throw new ApplicationException(ApplicationErrorCode.SHOP_ACCESS_DENIED);
        }
    }

    private Review loadOwnedReview(ReviewId reviewId, MemberId memberId) {
        Review review = reviewLoadPort.findById(reviewId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.REVIEW_NOT_FOUND));
        if (!review.getMemberId().equals(memberId)) {
            throw new ResourceNotFoundException(ApplicationErrorCode.REVIEW_NOT_FOUND);
        }
        return review;
    }
}
