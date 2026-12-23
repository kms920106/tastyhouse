package com.tastyhouse.domain.review.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewBlindStatusTest {

    @Test
    @DisplayName("APPROVED·REJECTED·EXPIRED·DELETED는 종결된 블라인드 요청에 속한다")
    void isTerminated_trueForApprovedRejectedExpiredDeleted() {
        assertThat(ReviewBlindStatus.APPROVED.isTerminated()).isTrue();
        assertThat(ReviewBlindStatus.REJECTED.isTerminated()).isTrue();
        assertThat(ReviewBlindStatus.EXPIRED.isTerminated()).isTrue();
        assertThat(ReviewBlindStatus.DELETED.isTerminated()).isTrue();
    }

    @Test
    @DisplayName("PENDING·CANCELED는 종결된 블라인드 요청에 속하지 않는다")
    void isTerminated_falseForPendingCanceled() {
        assertThat(ReviewBlindStatus.PENDING.isTerminated()).isFalse();
        assertThat(ReviewBlindStatus.CANCELED.isTerminated()).isFalse();
    }

    @Test
    @DisplayName("terminatedStatuses는 isTerminated와 동일한 집합을 반환한다")
    void terminatedStatuses_matchesIsTerminated() {
        assertThat(ReviewBlindStatus.terminatedStatuses())
            .containsExactlyInAnyOrder(
                ReviewBlindStatus.APPROVED,
                ReviewBlindStatus.REJECTED,
                ReviewBlindStatus.EXPIRED,
                ReviewBlindStatus.DELETED
            );

        for (ReviewBlindStatus status : ReviewBlindStatus.values()) {
            assertThat(ReviewBlindStatus.terminatedStatuses().contains(status))
                .isEqualTo(status.isTerminated());
        }
    }
}
