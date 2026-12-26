package com.tastyhouse.application.reviewblind.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.application.review.service.ReviewBlindRequestService;

@Component
class ReviewBlindExpirationExecutor {

    private final ReviewBlindRequestService reviewBlindRequestService;

    public ReviewBlindExpirationExecutor(ReviewBlindRequestService reviewBlindRequestService) {
        this.reviewBlindRequestService = reviewBlindRequestService;
    }

    @Transactional
    public void expire(Long requestId) {
        reviewBlindRequestService.expire(requestId);
    }
}
