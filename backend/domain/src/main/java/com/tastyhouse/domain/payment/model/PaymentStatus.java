package com.tastyhouse.domain.payment.model;

import java.util.Set;

public enum PaymentStatus {

    PENDING,
    COMPLETED,
    FAILED,
    CANCELLED;

    private static final Set<PaymentStatus> SETTLED = Set.of(COMPLETED, CANCELLED);

    private static final Set<PaymentStatus> AWAITING_PG_APPROVAL = Set.of(PENDING, FAILED);

    public static Set<PaymentStatus> settledStatuses() {
        return SETTLED;
    }

    public static Set<PaymentStatus> awaitingPgApprovalStatuses() {
        return AWAITING_PG_APPROVAL;
    }

    public boolean isSettled() {
        return SETTLED.contains(this);
    }

    public boolean isAwaitingPgApproval() {
        return AWAITING_PG_APPROVAL.contains(this);
    }
}
