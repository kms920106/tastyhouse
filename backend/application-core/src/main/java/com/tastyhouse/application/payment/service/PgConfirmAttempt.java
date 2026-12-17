package com.tastyhouse.application.payment.service;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

public record PgConfirmAttempt(
    String token
) {

    public String idempotencyKeyFor(String paymentKey) {
        return UUID.nameUUIDFromBytes((token + ":" + paymentKey).getBytes(StandardCharsets.UTF_8)).toString();
    }
}
