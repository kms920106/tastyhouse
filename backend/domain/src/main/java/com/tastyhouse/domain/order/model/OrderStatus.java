package com.tastyhouse.domain.order.model;

import java.util.Set;

import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;

public enum OrderStatus {

    PENDING,
    CONFIRMED,
    PREPARING,
    COMPLETED,
    CANCELLED;

    private static final Set<OrderStatus> IN_PROGRESS = Set.of(PENDING, CONFIRMED, PREPARING);

    public static OrderStatus from(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException e) {
            throw new DomainException(DomainErrorCode.ORDER_STATUS_UNKNOWN,
                DomainErrorCode.ORDER_STATUS_UNKNOWN.getDefaultMessage() + ": " + code);
        }
    }

    public static Set<OrderStatus> inProgressStatuses() {
        return IN_PROGRESS;
    }

    public boolean isInProgress() {
        return IN_PROGRESS.contains(this);
    }

    public boolean allowsRefundRequest() {
        return this == PREPARING || this == COMPLETED;
    }

    public boolean canTransitionTo(OrderStatus target) {
        return allowedTargets().contains(target);
    }

    private Set<OrderStatus> allowedTargets() {
        return switch (this) {
            case PENDING -> Set.of(CONFIRMED, CANCELLED);
            case CONFIRMED -> Set.of(PREPARING, CANCELLED);
            case PREPARING -> Set.of(COMPLETED);
            case COMPLETED, CANCELLED -> Set.of();
        };
    }
}
