package com.tastyhouse.domain.payment.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentStatusTest {

    @Test
    @DisplayName("COMPLETED·CANCELLED는 정산 완료 결제에 속한다")
    void isSettled_trueForCompletedCancelled() {
        assertThat(PaymentStatus.COMPLETED.isSettled()).isTrue();
        assertThat(PaymentStatus.CANCELLED.isSettled()).isTrue();
    }

    @Test
    @DisplayName("PENDING·FAILED는 정산 완료 결제에 속하지 않는다")
    void isSettled_falseForPendingFailed() {
        assertThat(PaymentStatus.PENDING.isSettled()).isFalse();
        assertThat(PaymentStatus.FAILED.isSettled()).isFalse();
    }

    @Test
    @DisplayName("settledStatuses는 isSettled와 동일한 집합을 반환한다")
    void settledStatuses_matchesIsSettled() {
        assertThat(PaymentStatus.settledStatuses())
            .containsExactlyInAnyOrder(
                PaymentStatus.COMPLETED,
                PaymentStatus.CANCELLED
            );

        for (PaymentStatus status : PaymentStatus.values()) {
            assertThat(PaymentStatus.settledStatuses().contains(status))
                .isEqualTo(status.isSettled());
        }
    }

    @Test
    @DisplayName("PENDING·FAILED는 PG 승인 대기 결제에 속한다")
    void isAwaitingPgApproval_trueForPendingFailed() {
        assertThat(PaymentStatus.PENDING.isAwaitingPgApproval()).isTrue();
        assertThat(PaymentStatus.FAILED.isAwaitingPgApproval()).isTrue();
    }

    @Test
    @DisplayName("COMPLETED·CANCELLED는 PG 승인 대기 결제에 속하지 않는다")
    void isAwaitingPgApproval_falseForCompletedCancelled() {
        assertThat(PaymentStatus.COMPLETED.isAwaitingPgApproval()).isFalse();
        assertThat(PaymentStatus.CANCELLED.isAwaitingPgApproval()).isFalse();
    }

    @Test
    @DisplayName("awaitingPgApprovalStatuses는 isAwaitingPgApproval와 동일한 집합을 반환한다")
    void awaitingPgApprovalStatuses_matchesIsAwaitingPgApproval() {
        assertThat(PaymentStatus.awaitingPgApprovalStatuses())
            .containsExactlyInAnyOrder(
                PaymentStatus.PENDING,
                PaymentStatus.FAILED
            );

        for (PaymentStatus status : PaymentStatus.values()) {
            assertThat(PaymentStatus.awaitingPgApprovalStatuses().contains(status))
                .isEqualTo(status.isAwaitingPgApproval());
        }
    }
}
