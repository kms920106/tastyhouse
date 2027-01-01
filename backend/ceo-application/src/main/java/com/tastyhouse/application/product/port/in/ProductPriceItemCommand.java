package com.tastyhouse.application.product.port.in;

public record ProductPriceItemCommand(
    Long priceId,
    String priceName,
    Integer deliveryPrice,
    Integer storePrice,
    Integer pickupPrice,
    Integer sort
) {
}
