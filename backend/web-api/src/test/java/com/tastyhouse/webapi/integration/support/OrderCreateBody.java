package com.tastyhouse.webapi.integration.support;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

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
    int quantity,
    List<OrderOptionSelection> options,
    LocalDateTime scheduledAt
) {

    public OrderCreateBody {
        options = options == null ? List.of() : List.copyOf(options);
    }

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
            productPrice - totalDiscountAmount, 1, List.of(), null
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
            productPrice + deliveryTipAmount, 1, List.of(), null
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
            productPrice - totalDiscountAmount + deliveryTipAmount, 1, List.of(), null
        );
    }

    public OrderCreateBody withTotalProductAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, value,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, quantity, options, scheduledAt);
    }

    public OrderCreateBody withProductDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, value, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, quantity, options, scheduledAt);
    }

    public OrderCreateBody withCouponDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, value, deliveryTipAmount, cupDepositAmount, finalAmount, quantity, options, scheduledAt);
    }

    public OrderCreateBody withTotalDiscountAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            value, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, quantity, options, scheduledAt);
    }

    public OrderCreateBody withDeliveryTipAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, value, cupDepositAmount, finalAmount, quantity, options, scheduledAt);
    }

    public OrderCreateBody withCupDepositAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, value, finalAmount, quantity, options, scheduledAt);
    }

    public OrderCreateBody withFinalAmount(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, value, quantity, options, scheduledAt);
    }

    public OrderCreateBody withQuantity(int value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount, value, options, scheduledAt);
    }

    public OrderCreateBody withOptions(List<OrderOptionSelection> value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount,
            quantity, value, scheduledAt);
    }

    public OrderCreateBody withScheduledAt(LocalDateTime value) {
        return new OrderCreateBody(shopId, orderMethod, productId, deliveryAddressId, memberCouponId, usePoint, totalProductAmount,
            totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount,
            quantity, options, value);
    }

    public String toJson() {
        String deliveryAddress = deliveryAddressId == null ? "" : ",\"deliveryAddressId\":" + deliveryAddressId;
        String cupDeposit = cupDepositAmount == null ? "" : ",\"cupDepositAmount\":" + cupDepositAmount;
        String schedule = scheduledAt == null
            ? "" : ",\"scheduledAt\":\"" + scheduledAt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME) + "\"";
        String coupon = memberCouponId == null ? "null" : String.valueOf(memberCouponId);
        String optionList = options.isEmpty() ? "" : options.stream()
            .map(option -> "{\"groupId\":%d,\"optionId\":%d}".formatted(option.groupId(), option.optionId()))
            .collect(Collectors.joining(",", ",\"options\":[", "]"));
        return """
            {"shopId":%d,"orderMethod":"%s","orderProducts":[{"productId":%d,"quantity":%d%s}]%s,"memberCouponId":%s,\
            "usePoint":%d,"totalProductAmount":%d,"totalDiscountAmount":%d,"productDiscountAmount":%d,\
            "couponDiscountAmount":%d,"deliveryTipAmount":%d%s,"finalAmount":%d%s}"""
            .formatted(shopId, orderMethod, productId, quantity, optionList, deliveryAddress, coupon, usePoint, totalProductAmount,
                totalDiscountAmount, productDiscountAmount, couponDiscountAmount, deliveryTipAmount, cupDeposit, finalAmount, schedule);
    }
}
