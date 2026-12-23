package com.tastyhouse.domain.product.model;

import java.util.Set;

import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;

public enum StorePriceVerificationStatus {

    PENDING("대기"),
    IN_PROGRESS("검수 중"),
    APPROVED("승인"),
    REJECTED("반려"),
    CANCELED("취소");

    private static final Set<StorePriceVerificationStatus> OPEN = Set.of(PENDING, IN_PROGRESS);

    private final String description;

    StorePriceVerificationStatus(String description) {
        this.description = description;
    }

    public static StorePriceVerificationStatus from(String code) {
        try {
            return valueOf(code);
        } catch (IllegalArgumentException e) {
            throw new DomainException(DomainErrorCode.SHOP_STORE_PRICE_VERIFICATION_STATUS_UNKNOWN,
                DomainErrorCode.SHOP_STORE_PRICE_VERIFICATION_STATUS_UNKNOWN.getDefaultMessage() + ": " + code);
        }
    }

    public static Set<StorePriceVerificationStatus> openStatuses() {
        return OPEN;
    }

    public boolean isOpen() {
        return OPEN.contains(this);
    }

    public String getDescription() {
        return this.description;
    }
}
