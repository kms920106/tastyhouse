package com.tastyhouse.webapi.integration.support;

public record OrderCreateBody(
    long shopId,
    String orderMethod,
    long productId,
    Long deliveryAddressId,
    Long memberCouponId,
    int usePoint,
    int totalProductAmount,
    int totalDiscountAmount,
    int productDiscountAmount,
    int couponDiscountAmount,
    int deliveryTipAmount,
    Integer cupDepositAmount,
    int finalAmount,
    int quantity
) {

    public static OrderCreateBody singleProduct(
        long shopId,
        String orderMethod,
        long productId,
        int productPrice,
        Long memberCouponId,
        int couponDiscountAmount,
        int usePoint
    ) {
        int totalDiscountAmount = couponDiscountAmount + usePoint;
        return new OrderCreateBody(
            shopId, orderMethod, productId, null, memberCouponId, usePoint,
            productPrice, totalDiscountAmount, 0, couponDiscountAmount, 0, null,
            productPrice - totalDiscountAmount, 1
        );
    }

    public static OrderCreateBody delivery(
        long shopId,
        long productId,
        int productPrice,
        long deliveryAddressId,
        int deliveryTipAmount
    ) {
        return new OrderCreateBody(
            shopId, "DELIVERY", productId, deliveryAddressId, null, 0,
            productPrice, 0, 0, 0, deliveryTipAmount, null,
            productPrice + deliveryTipAmount, 1
        );
    }

    public static OrderCreateBody deliveryWithBenefits(
        long shopId,
        long productId,
        int productPrice,
        long deliveryAddressId,
        int deliveryTipAmount,
        Long memberCouponId,
        int couponDiscountAmount,
        int usePoint
    ) {
        int totalDiscountAmount = couponDiscountAmount + usePoint;
        return new OrderCreateBody(
            shopId, "DELIVERY", productId, deliveryAddressId, memberCouponId, usePoint,
            productPrice, totalDiscountAmount, 0, couponDiscountAmount, deliveryTipAmount, null,
            productPrice - totalDiscountAmount + deliveryTipAmount, 1
        );
    }

    public OrderCreateBody withTotalProductAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, value,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, quantity);
    }

    public OrderCreateBody withProductDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, value, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, quantity);
    }

    public OrderCreateBody withCouponDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, value, deliveryTipAmount, cupDepositAmount, finalAmount, quantity);
    }

    public OrderCreateBody withTotalDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            value, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, quantity);
    }

    public OrderCreateBody withDeliveryTipAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, value, cupDepositAmount, finalAmount, quantity);
    }

    public OrderCreateBody withCupDepositAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, value, finalAmount, quantity);
    }

    public OrderCreateBody withFinalAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, value, quantity);
    }

    public OrderCreateBody withQuantity(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, value);
    }

    public String toJson() {
        String deliveryAddress = deliveryAddressId == null ? "" : ",\"deliveryAddressId\":" + deliveryAddressId;
        String cupDeposit = cupDepositAmount == null ? "" : ",\"cupDepositAmount\":" + cupDepositAmount;
        String coupon = memberCouponId == null ? "null" : String.valueOf(memberCouponId);
        return """
            {"shopId":%d,"orderMethod":"%s","orderProducts":[{"productId":%d,"quantity":%d}]%s,"memberCouponId":%s,\
            "usePoint":%d,"totalProductAmount":%d,"totalDiscountAmount":%d,"productDiscountAmount":%d,\
            "couponDiscountAmount":%d,"deliveryTipAmount":%d%s,"finalAmount":%d}"""
            .formatted(shopId, orderMethod, productId, quantity, deliveryAddress, coupon, usePoint, totalProductAmount,
                totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDeposit, finalAmount);
    }
}
