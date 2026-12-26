package com.tastyhouse.application.reviewblind.service;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.UnexpectedRollbackException;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.review.model.ReviewBlindReason;
import com.tastyhouse.domain.review.model.ReviewBlindRequest;
import com.tastyhouse.domain.review.model.ReviewBlindStatus;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.review.service.ReviewBlindRequestService;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReviewBlindSchedulerServiceTest {

    private static final LocalDateTime BLIND_UNTIL = LocalDateTime.of(2026, 9, 16, 10, 0);

    private final ReviewBlindRequestService reviewBlindRequestService = mock(ReviewBlindRequestService.class);
    private final ReviewBlindSchedulerService service = new ReviewBlindSchedulerService(
        reviewBlindRequestService, new ReviewBlindExpirationExecutor(reviewBlindRequestService));

    @Test
    @DisplayName("회원이 먼저 삭제에 동의해 한 건이 REVIEW_BLIND_REQUEST_NOT_APPROVED를 던져도 다음 건을 처리한다")
    void expireBlindedReviews_continuesAfterFailure() {
        when(reviewBlindRequestService.findExpirableBlinds(any()))
            .thenReturn(List.of(approvedRequest(1L), approvedRequest(2L)));
        doThrow(new DomainException(DomainErrorCode.REVIEW_BLIND_REQUEST_NOT_APPROVED))
            .when(reviewBlindRequestService).expire(1L);

        assertThatCode(service::expireBlindedReviews).doesNotThrowAnyException();

        InOrder processed = inOrder(reviewBlindRequestService);
        processed.verify(reviewBlindRequestService).expire(1L);
        processed.verify(reviewBlindRequestService).expire(2L);
    }

    @Test
    @DisplayName("한 건의 트랜잭션 커밋이 UnexpectedRollbackException으로 실패해도 다음 건을 처리한다")
    void expireBlindedReviews_continuesAfterCommitFailure() {
        ReviewBlindExpirationExecutor executor = mock(ReviewBlindExpirationExecutor.class);
        when(reviewBlindRequestService.findExpirableBlinds(any()))
            .thenReturn(List.of(approvedRequest(1L), approvedRequest(2L)));
        doThrow(new UnexpectedRollbackException("rollback-only")).when(executor).expire(1L);

        assertThatCode(new ReviewBlindSchedulerService(reviewBlindRequestService, executor)::expireBlindedReviews)
            .doesNotThrowAnyException();

        InOrder processed = inOrder(executor);
        processed.verify(executor).expire(1L);
        processed.verify(executor).expire(2L);
    }

    private static ReviewBlindRequest approvedRequest(long requestId) {
        return ReviewBlindRequest.reconstitute(
            requestId, ReviewId.of(100L + requestId), ShopId.of(1L), CeoId.of(7L), ReviewBlindReason.PROFANITY, null,
            ReviewBlindStatus.APPROVED, null, BLIND_UNTIL, null);
    }
}
