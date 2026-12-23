package com.tastyhouse.domain.product.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class StorePriceVerificationStatusTest {

    @Test
    @DisplayName("PENDING·IN_PROGRESS는 열린 가격 인증 요청에 속한다")
    void isOpen_trueForPendingInProgress() {
        assertThat(StorePriceVerificationStatus.PENDING.isOpen()).isTrue();
        assertThat(StorePriceVerificationStatus.IN_PROGRESS.isOpen()).isTrue();
    }

    @Test
    @DisplayName("APPROVED·REJECTED·CANCELED는 열린 가격 인증 요청에 속하지 않는다")
    void isOpen_falseForApprovedRejectedCanceled() {
        assertThat(StorePriceVerificationStatus.APPROVED.isOpen()).isFalse();
        assertThat(StorePriceVerificationStatus.REJECTED.isOpen()).isFalse();
        assertThat(StorePriceVerificationStatus.CANCELED.isOpen()).isFalse();
    }

    @Test
    @DisplayName("openStatuses는 isOpen와 동일한 집합을 반환한다")
    void openStatuses_matchesIsOpen() {
        assertThat(StorePriceVerificationStatus.openStatuses())
            .containsExactlyInAnyOrder(
                StorePriceVerificationStatus.PENDING,
                StorePriceVerificationStatus.IN_PROGRESS
            );

        for (StorePriceVerificationStatus status : StorePriceVerificationStatus.values()) {
            assertThat(StorePriceVerificationStatus.openStatuses().contains(status))
                .isEqualTo(status.isOpen());
        }
    }
}
