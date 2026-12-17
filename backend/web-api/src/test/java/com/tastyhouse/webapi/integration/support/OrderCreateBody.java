package com.tastyhouse.webapi.integration.support;

public record OrderCreateBody(
    long shopId,
    String orderMethod,
    long productId,
    Long memberCouponId,
    int usePoint,
    int totalProductAmount,
    int totalDiscountAmount,
    int productDiscountAmount,
    int couponDiscountAmount,
    int deliveryTipAmount,
    Integer cupDepositAmount,
    int finalAmount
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
            shopId, orderMethod, productId, memberCouponId, usePoint,
            productPrice, totalDiscountAmount, 0, couponDiscountAmount, 0, null,
            productPrice - totalDiscountAmount
        );
    }

    public OrderCreateBody withTotalProductAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, memberCouponId, usePoint, value,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount);
    }

    public OrderCreateBody withProductDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, value, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount);
    }

    public OrderCreateBody withCouponDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, value, deliveryTipAmount, cupDepositAmount, finalAmount);
    }

    public OrderCreateBody withTotalDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, memberCouponId, usePoint, totalProductAmount,
            value, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount);
    }

    public OrderCreateBody withDeliveryTipAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, value, cupDepositAmount, finalAmount);
    }

    public OrderCreateBody withCupDepositAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, value, finalAmount);
    }

    public OrderCreateBody withFinalAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, value);
    }

    public String toJson() {
        String cupDeposit = cupDepositAmount == null ? "" : ",\"cupDepositAmount\":" + cupDepositAmount;
        String coupon = memberCouponId == null ? "null" : String.valueOf(memberCouponId);
        return """
            {"shopId":%d,"orderMethod":"%s","orderProducts":[{"productId":%d,"quantity":1}],"memberCouponId":%s,\
            "usePoint":%d,"totalProductAmount":%d,"totalDiscountAmount":%d,"productDiscountAmount":%d,\
            "couponDiscountAmount":%d,"deliveryTipAmount":%d%s,"finalAmount":%d}"""
            .formatted(shopId, orderMethod, productId, coupon, usePoint, totalProductAmount, totalDiscountAmount,
                productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDeposit, finalAmount);
    }
}
