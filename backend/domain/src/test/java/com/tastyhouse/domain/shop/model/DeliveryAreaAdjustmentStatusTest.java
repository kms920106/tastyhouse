package com.tastyhouse.domain.shop.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeliveryAreaAdjustmentStatusTest {

    @Test
    @DisplayName("PENDING·IN_PROGRESS는 열린 배달 권역 조정 요청에 속한다")
    void isOpen_trueForPendingInProgress() {
        assertThat(DeliveryAreaAdjustmentStatus.PENDING.isOpen()).isTrue();
        assertThat(DeliveryAreaAdjustmentStatus.IN_PROGRESS.isOpen()).isTrue();
    }

    @Test
    @DisplayName("COMPLETED·REJECTED·CANCELED는 열린 배달 권역 조정 요청에 속하지 않는다")
    void isOpen_falseForCompletedRejectedCanceled() {
        assertThat(DeliveryAreaAdjustmentStatus.COMPLETED.isOpen()).isFalse();
        assertThat(DeliveryAreaAdjustmentStatus.REJECTED.isOpen()).isFalse();
        assertThat(DeliveryAreaAdjustmentStatus.CANCELED.isOpen()).isFalse();
    }

    @Test
    @DisplayName("openStatuses는 isOpen와 동일한 집합을 반환한다")
    void openStatuses_matchesIsOpen() {
        assertThat(DeliveryAreaAdjustmentStatus.openStatuses())
            .containsExactlyInAnyOrder(
                DeliveryAreaAdjustmentStatus.PENDING,
                DeliveryAreaAdjustmentStatus.IN_PROGRESS
            );

        for (DeliveryAreaAdjustmentStatus status : DeliveryAreaAdjustmentStatus.values()) {
            assertThat(DeliveryAreaAdjustmentStatus.openStatuses().contains(status))
                .isEqualTo(status.isOpen());
        }
    }
}
