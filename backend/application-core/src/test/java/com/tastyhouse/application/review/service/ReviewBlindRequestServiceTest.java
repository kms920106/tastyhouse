package com.tastyhouse.application.review.service;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.review.event.ReviewBlindApprovedEvent;
import com.tastyhouse.domain.review.event.ReviewRatingAffectedEvent;
import com.tastyhouse.domain.review.model.Review;
import com.tastyhouse.domain.review.model.ReviewBlindReason;
import com.tastyhouse.domain.review.model.ReviewBlindRequest;
import com.tastyhouse.domain.review.model.ReviewBlindRequestAttachment;
import com.tastyhouse.domain.review.model.ReviewBlindStatus;
import com.tastyhouse.domain.review.vo.ReviewId;
import com.tastyhouse.domain.shop.model.ShopRequestIndex;
import com.tastyhouse.domain.shop.model.ShopRequestStatus;
import com.tastyhouse.domain.shop.model.ShopRequestType;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.service.ShopRequestIndexRecorder;
import com.tastyhouse.testsupport.review.service.FakeDomainEventPublisher;
import com.tastyhouse.testsupport.review.service.FakeReviewBlindRequestAttachmentSavePort;
import com.tastyhouse.testsupport.review.service.FakeReviewBlindRequestPersistence;
import com.tastyhouse.testsupport.review.service.FakeReviewImageSavePort;
import com.tastyhouse.testsupport.review.service.FakeReviewLikePersistence;
import com.tastyhouse.testsupport.review.service.FakeReviewPersistence;
import com.tastyhouse.testsupport.review.service.FakeReviewTagSavePort;
import com.tastyhouse.testsupport.review.service.FakeShopRequestIndexPersistence;
import com.tastyhouse.testsupport.review.service.FakeTagPersistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class ReviewBlindRequestServiceTest {

    private static final Long SHOP_ID = 1L;
    private static final Long CEO_ID = 7L;
    private static final Long REVIEWER_MEMBER_ID = 42L;
    private static final Long OTHER_MEMBER_ID = 99L;
    private static final Long REVIEW_ID = 100L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 17, 10, 0);

    private FakeReviewPersistence reviewPersistence;
    private FakeReviewBlindRequestPersistence reviewBlindRequestPersistence;
    private FakeReviewBlindRequestAttachmentSavePort attachmentSavePort;
    private FakeDomainEventPublisher domainEventPublisher;
    private FakeShopRequestIndexPersistence shopRequestIndexPersistence;
    private ReviewBlindRequestService reviewBlindRequestService;

    @BeforeEach
    void setUp() {
        reviewPersistence = new FakeReviewPersistence();
        reviewBlindRequestPersistence = new FakeReviewBlindRequestPersistence();
        attachmentSavePort = new FakeReviewBlindRequestAttachmentSavePort();
        domainEventPublisher = new FakeDomainEventPublisher();
        shopRequestIndexPersistence = new FakeShopRequestIndexPersistence();

        FakeReviewLikePersistence fakeReviewLikePersistence = new FakeReviewLikePersistence();
        FakeTagPersistence fakeTagPersistence = new FakeTagPersistence();
        ReviewLifecycleService reviewLifecycleService = new ReviewLifecycleService(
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

        reviewBlindRequestService = new ReviewBlindRequestService(
            reviewBlindRequestPersistence,
            reviewBlindRequestPersistence,
            attachmentSavePort,
            reviewPersistence,
            reviewPersistence,
            reviewLifecycleService,
            new ShopRequestIndexRecorder(shopRequestIndexPersistence, shopRequestIndexPersistence),
            domainEventPublisher
        );

        saveReview();
    }

    private void saveReview() {
        reviewPersistence.save(Review.reconstitute(
            REVIEW_ID,
            ShopId.of(SHOP_ID),
            null,
            MemberId.of(REVIEWER_MEMBER_ID),
            "국물이 진하고 맛있었어요.",
            4.5, 4.5, 4.0, 4.0, 4.5, 5.0, 4.5,
            true,
            null,
            false,
            false,
            null,
            null,
            NOW.minusDays(1)
        ));
    }

    private Long request() {
        return reviewBlindRequestService.request(
            SHOP_ID, REVIEW_ID, CEO_ID, ReviewBlindReason.PROFANITY, null, null
        );
    }

    private void assertRatingAffectedPublished(int times) {
        assertThat(domainEventPublisher.publishedEvents())
            .filteredOn(ReviewRatingAffectedEvent.class::isInstance)
            .map(ReviewRatingAffectedEvent.class::cast)
            .hasSize(times)
            .allSatisfy(event -> {
                assertThat(event.reviewId()).isEqualTo(ReviewId.of(REVIEW_ID));
                assertThat(event.shopId()).isEqualTo(ShopId.of(SHOP_ID));
            });
    }

    @Nested
    @DisplayName("1회 제한")
    class OnceOnly {

        @Test
        @DisplayName("종결된 요청이 있으면 재신청할 수 없다 — 승인 후")
        void cannotRequestAgainAfterApproved() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            BusinessException exception = catchThrowableOfType(
                ReviewBlindRequestServiceTest.this::request, BusinessException.class
            );

            assertThat(exception.getErrorCode()).isEqualTo(ApplicationErrorCode.REVIEW_BLIND_REQUEST_ALREADY_USED);
        }

        @Test
        @DisplayName("종결된 요청이 있으면 재신청할 수 없다 — 반려 후")
        void cannotRequestAgainAfterRejected() {
            Long requestId = request();
            reviewBlindRequestService.reject(requestId, "위반 사실이 확인되지 않습니다.");

            BusinessException exception = catchThrowableOfType(
                ReviewBlindRequestServiceTest.this::request, BusinessException.class
            );

            assertThat(exception.getErrorCode()).isEqualTo(ApplicationErrorCode.REVIEW_BLIND_REQUEST_ALREADY_USED);
        }

        @Test
        @DisplayName("취소한 건은 1회를 소진하지 않아 재신청할 수 있다")
        void canRequestAgainAfterCanceled() {
            Long requestId = request();
            reviewBlindRequestService.cancel(requestId, SHOP_ID);

            assertThatCode(ReviewBlindRequestServiceTest.this::request).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("대기중인 요청이 있으면 중복 접수를 막는다(1회 제한과 구분되는 에러코드)")
        void cannotRequestWhilePending() {
            request();

            BusinessException exception = catchThrowableOfType(
                ReviewBlindRequestServiceTest.this::request, BusinessException.class
            );

            assertThat(exception.getErrorCode()).isEqualTo(ApplicationErrorCode.REVIEW_BLIND_REQUEST_ALREADY_PENDING);
        }
    }

    @Nested
    @DisplayName("승인")
    class Approve {

        @Test
        @DisplayName("승인하면 재노출 기한이 승인 시각 + 30일로 설정되고 리뷰가 숨겨진다")
        void approveSetsBlindUntilAndHidesReview() {
            Long requestId = request();

            reviewBlindRequestService.approve(requestId, NOW);

            ReviewBlindRequest saved = reviewBlindRequestPersistence
                .findById(com.tastyhouse.domain.review.vo.ReviewBlindRequestId.of(requestId))
                .orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(ReviewBlindStatus.APPROVED);
            assertThat(saved.getBlindUntil())
                .isEqualTo(NOW.plusDays(ReviewBlindRequest.BLIND_PERIOD_DAYS));
            assertThat(reviewPersistence.findById(ReviewId.of(REVIEW_ID)).orElseThrow().isHidden()).isTrue();
            assertThat(reviewBlindRequestPersistence.lockedIds()).containsOnly(requestId);
            assertThat(reviewPersistence.lockedIds()).containsOnly(REVIEW_ID);
        }

        @Test
        @DisplayName("승인하면 리뷰 작성자에게 보낼 알림 이벤트를 발행한다")
        void approvePublishesEvent() {
            Long requestId = request();

            reviewBlindRequestService.approve(requestId, NOW);

            ReviewBlindApprovedEvent event = domainEventPublisher.publishedEvents().stream()
                .filter(ReviewBlindApprovedEvent.class::isInstance)
                .map(ReviewBlindApprovedEvent.class::cast)
                .findFirst()
                .orElseThrow();
            assertThat(event.reviewerMemberId()).isEqualTo(MemberId.of(REVIEWER_MEMBER_ID));
            assertThat(event.blindUntil()).isEqualTo(NOW.plusDays(ReviewBlindRequest.BLIND_PERIOD_DAYS));
        }

        @Test
        @DisplayName("승인하면 리뷰가 숨겨지므로 가게 평점 재계산 이벤트를 발행한다")
        void approvePublishesRatingAffected() {
            reviewBlindRequestService.approve(request(), NOW);

            assertRatingAffectedPublished(1);
        }
    }

    @Nested
    @DisplayName("고객 삭제 동의")
    class ConsentToDelete {

        @Test
        @DisplayName("동의하면 요청이 삭제 처리로 종결되고 리뷰가 삭제된다")
        void consentDeletesReview() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            reviewBlindRequestService.consentToDelete(
                ReviewId.of(REVIEW_ID), MemberId.of(REVIEWER_MEMBER_ID)
            );

            ReviewBlindRequest saved = reviewBlindRequestPersistence
                .findById(com.tastyhouse.domain.review.vo.ReviewBlindRequestId.of(requestId))
                .orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(ReviewBlindStatus.DELETED);
            assertThat(saved.getBlindUntil()).isNull();
            assertThat(reviewPersistence.findById(ReviewId.of(REVIEW_ID))).isEmpty();
            assertThat(reviewBlindRequestPersistence.lockedIds()).containsExactly(requestId, requestId);
        }

        @Test
        @DisplayName("타인의 리뷰에 동의하면 404다 — 게시중단된 비공개 리뷰라 존재를 숨긴다")
        void cannotConsentToOthersReview() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            ResourceNotFoundException exception = catchThrowableOfType(
                () -> reviewBlindRequestService.consentToDelete(
                    ReviewId.of(REVIEW_ID), MemberId.of(OTHER_MEMBER_ID)
                ),
                ResourceNotFoundException.class
            );

            assertThat(exception.getErrorCode()).isEqualTo(ApplicationErrorCode.REVIEW_NOT_FOUND);
            assertThat(reviewPersistence.findById(ReviewId.of(REVIEW_ID))).isPresent();
        }

        @Test
        @DisplayName("게시중단 상태가 아니면 동의할 수 없다")
        void cannotConsentWhenNotApproved() {
            request();

            BusinessException exception = catchThrowableOfType(
                () -> reviewBlindRequestService.consentToDelete(
                    ReviewId.of(REVIEW_ID), MemberId.of(REVIEWER_MEMBER_ID)
                ),
                BusinessException.class
            );

            assertThat(exception.getErrorCode()).isEqualTo(DomainErrorCode.REVIEW_BLIND_REQUEST_NOT_APPROVED);
        }

        @Test
        @DisplayName("삭제 거부는 아무 전이도 하지 않는다 — 30일 배치가 처리한다")
        void rejectDeletionDoesNotTransition() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            reviewBlindRequestService.rejectDeletion(
                ReviewId.of(REVIEW_ID), MemberId.of(REVIEWER_MEMBER_ID)
            );

            ReviewBlindRequest saved = reviewBlindRequestPersistence
                .findById(com.tastyhouse.domain.review.vo.ReviewBlindRequestId.of(requestId))
                .orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(ReviewBlindStatus.APPROVED);
            assertThat(reviewPersistence.findById(ReviewId.of(REVIEW_ID))).isPresent();
        }
    }

    @Nested
    @DisplayName("만료 재노출")
    class Expire {

        @Test
        @DisplayName("만료하면 요청이 재노출 상태가 되고 리뷰 숨김이 풀린다")
        void expireUnhidesReview() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            reviewBlindRequestService.expire(requestId);

            ReviewBlindRequest saved = reviewBlindRequestPersistence
                .findById(com.tastyhouse.domain.review.vo.ReviewBlindRequestId.of(requestId))
                .orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(ReviewBlindStatus.EXPIRED);
            assertThat(reviewPersistence.findById(ReviewId.of(REVIEW_ID)).orElseThrow().isHidden()).isFalse();
            assertThat(reviewBlindRequestPersistence.lockedIds()).containsExactly(requestId, requestId);
            assertThat(reviewPersistence.lockedIds()).containsExactly(REVIEW_ID, REVIEW_ID);
        }

        @Test
        @DisplayName("만료하면 리뷰가 다시 노출되므로 가게 평점 재계산 이벤트를 발행한다")
        void expirePublishesRatingAffected() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            reviewBlindRequestService.expire(requestId);

            assertRatingAffectedPublished(2);
        }

        @Test
        @DisplayName("회원이 먼저 삭제에 동의한 요청은 만료가 덮어쓰지 않고 REVIEW_BLIND_REQUEST_NOT_APPROVED로 거절된다")
        void cannotExpireAfterConsent() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);
            reviewBlindRequestService.consentToDelete(
                ReviewId.of(REVIEW_ID), MemberId.of(REVIEWER_MEMBER_ID)
            );

            BusinessException exception = catchThrowableOfType(
                () -> reviewBlindRequestService.expire(requestId), BusinessException.class
            );

            assertThat(exception.getErrorCode()).isEqualTo(DomainErrorCode.REVIEW_BLIND_REQUEST_NOT_APPROVED);
            assertThat(reviewBlindRequestPersistence
                .findById(com.tastyhouse.domain.review.vo.ReviewBlindRequestId.of(requestId))
                .orElseThrow()
                .getStatus()).isEqualTo(ReviewBlindStatus.DELETED);
        }

        @Test
        @DisplayName("기한이 지난 건만 만료 대상으로 조회된다")
        void findsOnlyExpiredBlinds() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);
            LocalDateTime blindUntil = NOW.plusDays(ReviewBlindRequest.BLIND_PERIOD_DAYS);

            assertThat(reviewBlindRequestService.findExpirableBlinds(blindUntil.minusSeconds(1))).isEmpty();
            assertThat(reviewBlindRequestService.findExpirableBlinds(blindUntil)).hasSize(1);
        }

        @Test
        @DisplayName("리뷰가 이미 삭제됐어도 요청은 종결된다 — 다음 주기에 같은 건을 다시 집지 않는다")
        void expireSucceedsWhenReviewAlreadyDeleted() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);
            reviewPersistence.deleteById(ReviewId.of(REVIEW_ID));

            assertThatCode(() -> reviewBlindRequestService.expire(requestId)).doesNotThrowAnyException();

            ReviewBlindRequest saved = reviewBlindRequestPersistence
                .findById(com.tastyhouse.domain.review.vo.ReviewBlindRequestId.of(requestId))
                .orElseThrow();
            assertThat(saved.getStatus()).isEqualTo(ReviewBlindStatus.EXPIRED);
        }
    }

    @Nested
    @DisplayName("요청처리 현황 인덱스 동기화")
    class IndexSync {

        @Test
        @DisplayName("만료 재노출은 통합 현황에서 종결(승인)로 보인다")
        void expiredMapsToApproved() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            reviewBlindRequestService.expire(requestId);

            assertThat(shopRequestIndexPersistence.require(ShopRequestType.REVIEW_BLIND, requestId).getStatus())
                .isEqualTo(ShopRequestStatus.APPROVED);
        }

        @Test
        @DisplayName("고객 동의 삭제도 통합 현황에서 종결(승인)로 보인다")
        void deletedMapsToApproved() {
            Long requestId = request();
            reviewBlindRequestService.approve(requestId, NOW);

            reviewBlindRequestService.consentToDelete(
                ReviewId.of(REVIEW_ID), MemberId.of(REVIEWER_MEMBER_ID)
            );

            assertThat(shopRequestIndexPersistence.require(ShopRequestType.REVIEW_BLIND, requestId).getStatus())
                .isEqualTo(ShopRequestStatus.APPROVED);
        }

        @Test
        @DisplayName("반려는 통합 현황에도 반려로 기록되고 사유가 남는다")
        void rejectedMapsToRejected() {
            Long requestId = request();

            reviewBlindRequestService.reject(requestId, "위반 사실이 확인되지 않습니다.");

            ShopRequestIndex index = shopRequestIndexPersistence.require(ShopRequestType.REVIEW_BLIND, requestId);
            assertThat(index.getStatus()).isEqualTo(ShopRequestStatus.REJECTED);
            assertThat(index.getRejectReason()).isEqualTo("위반 사실이 확인되지 않습니다.");
        }
    }

    @Nested
    @DisplayName("증빙 서류 첨부")
    class Attachments {

        @Test
        @DisplayName("첨부 파일에 1부터 순번이 부여된다")
        void attachmentsGetSequentialSort() {
            reviewBlindRequestService.request(
                SHOP_ID, REVIEW_ID, CEO_ID, ReviewBlindReason.PRIVACY, null, List.of(11L, 22L, 33L)
            );

            assertThat(attachmentSavePort.saved())
                .extracting(attachment -> attachment.getAttachmentFileId().value(), ReviewBlindRequestAttachment::getSort)
                .containsExactly(
                    org.assertj.core.api.Assertions.tuple(11L, 1),
                    org.assertj.core.api.Assertions.tuple(22L, 2),
                    org.assertj.core.api.Assertions.tuple(33L, 3)
                );
        }

        @Test
        @DisplayName("첨부가 없으면 아무것도 적재하지 않는다")
        void noAttachmentsSavedWhenEmpty() {
            request();

            assertThat(attachmentSavePort.saved()).isEmpty();
        }
    }
}
