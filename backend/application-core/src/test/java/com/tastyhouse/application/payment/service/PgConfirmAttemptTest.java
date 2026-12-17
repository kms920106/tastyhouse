package com.tastyhouse.application.payment.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PgConfirmAttemptTest {

    private static final PgConfirmAttempt ATTEMPT = new PgConfirmAttempt("token-1");

    @Test
    @DisplayName("토큰과 paymentKey가 같으면 멱등키도 같다")
    void sameInputsProduceSameKey() {
        assertThat(new PgConfirmAttempt("token-1").idempotencyKeyFor("payment-key"))
            .isEqualTo(ATTEMPT.idempotencyKeyFor("payment-key"));
    }

    @Test
    @DisplayName("토큰이 다르면 멱등키가 다르다")
    void differentTokenProducesDifferentKey() {
        assertThat(new PgConfirmAttempt("token-2").idempotencyKeyFor("payment-key"))
            .isNotEqualTo(ATTEMPT.idempotencyKeyFor("payment-key"));
    }

    @Test
    @DisplayName("사용자가 다시 인증해 paymentKey가 바뀌면 멱등키가 다르다")
    void differentPaymentKeyProducesDifferentKey() {
        assertThat(ATTEMPT.idempotencyKeyFor("payment-key-2"))
            .isNotEqualTo(ATTEMPT.idempotencyKeyFor("payment-key"));
    }

    @Test
    @DisplayName("멱등키는 paymentKey 길이와 무관하게 36자이고 paymentKey를 그대로 담지 않는다")
    void keyIsFixedLengthAndHidesPaymentKey() {
        String paymentKey = "k".repeat(500);

        assertThat(ATTEMPT.idempotencyKeyFor(paymentKey)).hasSize(36);
        assertThat(ATTEMPT.idempotencyKeyFor("pk-1")).hasSize(36).doesNotContain("pk-1");
    }
}
