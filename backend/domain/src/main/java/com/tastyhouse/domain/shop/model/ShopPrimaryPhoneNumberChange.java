package com.tastyhouse.domain.shop.model;

import java.util.List;

public record ShopPrimaryPhoneNumberChange(
    List<ShopPhoneNumber> releasedPrimaries,
    ShopPhoneNumber newPrimary
) {

    public ShopPrimaryPhoneNumberChange {
        releasedPrimaries = List.copyOf(releasedPrimaries);
    }

    public ShopPhoneNumber previousPrimary() {
        return releasedPrimaries.isEmpty() ? null : releasedPrimaries.getLast();
    }
}
