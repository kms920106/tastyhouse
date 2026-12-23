package com.tastyhouse.domain.shop.model;

import java.util.Set;

import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;

public enum DeliveryAreaAdjustmentStatus {

    PENDING,
    IN_PROGRESS,
    COMPLETED,
    REJECTED,
    CANCELED;

    private static final Set<DeliveryAreaAdjustmentStatus> OPEN = Set.of(PENDING, IN_PROGRESS);

    public static DeliveryAreaAdjustmentStatus from(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException e) {
            throw new DomainException(DomainErrorCode.DELIVERY_AREA_ADJUSTMENT_STATUS_UNKNOWN,
                DomainErrorCode.DELIVERY_AREA_ADJUSTMENT_STATUS_UNKNOWN.getDefaultMessage() + ": " + code);
        }
    }

    public static Set<DeliveryAreaAdjustmentStatus> openStatuses() {
        return OPEN;
    }

    public boolean isOpen() {
        return OPEN.contains(this);
    }
}
