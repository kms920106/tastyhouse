package com.tastyhouse.domain.shop.model;

public record ShopPhoneNumberRemoval(
    ShopPhoneNumber removed,
    ShopPhoneNumber newPrimary,
    boolean primaryChanged
) {
}
