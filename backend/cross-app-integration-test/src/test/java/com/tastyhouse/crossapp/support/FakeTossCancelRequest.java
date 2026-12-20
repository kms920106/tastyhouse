package com.tastyhouse.crossapp.support;

import java.time.Instant;

public record FakeTossCancelRequest(
    String paymentKey,
    String cancelReason,
    Integer refundableAmount,
    Instant receivedAt
) {
}
