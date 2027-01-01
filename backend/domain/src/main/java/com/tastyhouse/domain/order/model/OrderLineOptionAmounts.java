package com.tastyhouse.domain.order.model;

public record OrderLineOptionAmounts(
    int totalOptionPrice,
    int totalDepositAmount,
    int totalPersonalCupDiscount
) {

    public int applicablePersonalCupDiscount(int effectivePrice) {
        int unitPrice = Math.max(Math.addExact(effectivePrice, totalOptionPrice), 0);
        return Math.min(totalPersonalCupDiscount, unitPrice);
    }
}
