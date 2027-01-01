package com.tastyhouse.domain.order.model;

import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.order.vo.OrderProductId;
import com.tastyhouse.domain.product.vo.ProductId;

public class OrderProduct {

    private final Long id;
    private final OrderId orderId;
    private final ProductId productId;
    private final String name;

    private final String priceName;
    private final UploadedFileId imageFileId;
    private final int quantity;
    private final int originalPrice;
    private final Integer discountPrice;
    private int totalOptionPrice;
    private int totalPrice;

    private int cupDepositAmount;

    private OrderProduct(
        Long id,
        OrderId orderId,
        ProductId productId,
        String name,
        String priceName,
        UploadedFileId imageFileId,
        int quantity,
        int originalPrice,
        Integer discountPrice,
        int totalOptionPrice,
        int totalPrice,
        int cupDepositAmount
    ) {
        this.id = id;
        this.orderId = orderId;
        this.productId = productId;
        this.name = name;
        this.priceName = priceName;
        this.imageFileId = imageFileId;
        this.quantity = quantity;
        this.originalPrice = originalPrice;
        this.discountPrice = discountPrice;
        this.totalOptionPrice = totalOptionPrice;
        this.totalPrice = totalPrice;
        this.cupDepositAmount = cupDepositAmount;
    }

    public static OrderProduct of(
        OrderId orderId,
        ProductId productId,
        String name,
        String priceName,
        UploadedFileId imageFileId,
        int quantity,
        int originalPrice,
        Integer discountPrice,
        int totalOptionPrice,
        int totalPrice,
        int cupDepositAmount
    ) {
        return new OrderProduct(
            null,
            orderId,
            productId,
            name,
            priceName,
            imageFileId,
            quantity,
            originalPrice,
            discountPrice,
            totalOptionPrice,
            totalPrice,
            cupDepositAmount
        );
    }

    public static OrderProduct reconstitute(
        Long id,
        OrderId orderId,
        ProductId productId,
        String name,
        String priceName,
        UploadedFileId imageFileId,
        int quantity,
        int originalPrice,
        Integer discountPrice,
        int totalOptionPrice,
        int totalPrice,
        int cupDepositAmount
    ) {
        return new OrderProduct(
            id,
            orderId,
            productId,
            name,
            priceName,
            imageFileId,
            quantity,
            originalPrice,
            discountPrice,
            totalOptionPrice,
            totalPrice,
            cupDepositAmount
        );
    }

    public void updatePrices(int totalOptionPrice, int totalPrice, int cupDepositAmount) {
        this.totalOptionPrice = totalOptionPrice;
        this.totalPrice = totalPrice;
        this.cupDepositAmount = cupDepositAmount;
    }

    public int getCupDepositAmount() {
        return this.cupDepositAmount;
    }

    public Long getId() {
        return this.id;
    }

    public OrderId getOrderId() {
        return this.orderId;
    }

    public ProductId getProductId() {
        return this.productId;
    }

    public String getName() {
        return this.name;
    }

    public String getPriceName() {
        return this.priceName;
    }

    public UploadedFileId getImageFileId() {
        return this.imageFileId;
    }

    public int getQuantity() {
        return this.quantity;
    }

    public int getOriginalPrice() {
        return this.originalPrice;
    }

    public Integer getDiscountPrice() {
        return this.discountPrice;
    }

    public int getTotalOptionPrice() {
        return this.totalOptionPrice;
    }

    public int getTotalPrice() {
        return this.totalPrice;
    }

    public OrderProductId getOrderProductId() {
        return OrderProductId.of(this.id);
    }
}
