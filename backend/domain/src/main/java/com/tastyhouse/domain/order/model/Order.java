package com.tastyhouse.domain.order.model;

import java.time.LocalDateTime;

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.vo.OrderDeliveryDestination;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.order.vo.OrderSchedule;
import com.tastyhouse.domain.shared.model.OrderMethod;
import com.tastyhouse.domain.shop.vo.ShopId;

public class Order {

    private final Long id;
    private final MemberId memberId;
    private final ShopId shopId;
    private final String orderNumber;
    private final OrderMethod orderMethod;
    private OrderStatus orderStatus;
    private final String ordererName;
    private final String ordererPhone;
    private final String ordererEmail;
    private int totalProductAmount;
    private int productDiscountAmount;
    private int couponDiscountAmount;
    private int pointDiscountAmount;
    private int totalDiscountAmount;
    private int deliveryTipAmount;

    private int cupDepositAmount;
    private int finalAmount;
    private OrderDeliveryDestination deliveryDestination;
    private OrderSchedule schedule;
    private MemberCouponId memberCouponId;
    private int usedPoint;
    private int earnedPoint;
    private boolean deleted;
    private final LocalDateTime createdAt;
    private final LocalDateTime updatedAt;

    private Order(
        Long id,
        MemberId memberId,
        ShopId shopId,
        String orderNumber,
        OrderMethod orderMethod,
        OrderStatus orderStatus,
        String ordererName,
        String ordererPhone,
        String ordererEmail,
        int totalProductAmount,
        int productDiscountAmount,
        int couponDiscountAmount,
        int pointDiscountAmount,
        int totalDiscountAmount,
        int deliveryTipAmount,
        int cupDepositAmount,
        int finalAmount,
        OrderDeliveryDestination deliveryDestination,
        OrderSchedule schedule,
        MemberCouponId memberCouponId,
        int usedPoint,
        int earnedPoint,
        boolean deleted,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
    ) {
        this.id = id;
        this.memberId = memberId;
        this.shopId = shopId;
        this.orderNumber = orderNumber;
        this.orderMethod = orderMethod;
        this.orderStatus = orderStatus;
        this.ordererName = ordererName;
        this.ordererPhone = ordererPhone;
        this.ordererEmail = ordererEmail;
        this.totalProductAmount = totalProductAmount;
        this.productDiscountAmount = productDiscountAmount;
        this.couponDiscountAmount = couponDiscountAmount;
        this.pointDiscountAmount = pointDiscountAmount;
        this.totalDiscountAmount = totalDiscountAmount;
        this.deliveryTipAmount = deliveryTipAmount;
        this.cupDepositAmount = cupDepositAmount;
        this.finalAmount = finalAmount;
        this.deliveryDestination = deliveryDestination;
        this.schedule = schedule;
        this.memberCouponId = memberCouponId;
        this.usedPoint = usedPoint;
        this.earnedPoint = earnedPoint;
        this.deleted = deleted;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static Order of(
        MemberId memberId,
        ShopId shopId,
        String orderNumber,
        OrderMethod orderMethod,
        OrderStatus orderStatus,
        String ordererName,
        String ordererPhone,
        String ordererEmail,
        int totalProductAmount,
        int productDiscountAmount,
        int couponDiscountAmount,
        int pointDiscountAmount,
        int totalDiscountAmount,
        int deliveryTipAmount,
        int cupDepositAmount,
        int finalAmount,
        OrderDeliveryDestination deliveryDestination,
        OrderSchedule schedule,
        MemberCouponId memberCouponId,
        int usedPoint,
        int earnedPoint
    ) {
        validateAmountConsistency(
            totalProductAmount,
            productDiscountAmount,
            couponDiscountAmount,
            pointDiscountAmount,
            totalDiscountAmount,
            deliveryTipAmount,
            cupDepositAmount,
            finalAmount,
            usedPoint
        );

        return new Order(
            null,
            memberId,
            shopId,
            orderNumber,
            orderMethod,
            orderStatus != null ? orderStatus : OrderStatus.PENDING,
            ordererName,
            ordererPhone,
            ordererEmail,
            totalProductAmount,
            productDiscountAmount,
            couponDiscountAmount,
            pointDiscountAmount,
            totalDiscountAmount,
            deliveryTipAmount,
            cupDepositAmount,
            finalAmount,
            deliveryDestination != null ? deliveryDestination : OrderDeliveryDestination.none(),
            schedule != null ? schedule : OrderSchedule.none(),
            memberCouponId,
            usedPoint,
            earnedPoint,
            false,
            null,
            null
        );
    }

    public static Order reconstitute(
        Long id,
        MemberId memberId,
        ShopId shopId,
        String orderNumber,
        OrderMethod orderMethod,
        OrderStatus orderStatus,
        String ordererName,
        String ordererPhone,
        String ordererEmail,
        int totalProductAmount,
        int productDiscountAmount,
        int couponDiscountAmount,
        int pointDiscountAmount,
        int totalDiscountAmount,
        int deliveryTipAmount,
        int cupDepositAmount,
        int finalAmount,
        OrderDeliveryDestination deliveryDestination,
        OrderSchedule schedule,
        MemberCouponId memberCouponId,
        int usedPoint,
        int earnedPoint,
        boolean deleted,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
    ) {
        return new Order(
            id,
            memberId,
            shopId,
            orderNumber,
            orderMethod,
            orderStatus,
            ordererName,
            ordererPhone,
            ordererEmail,
            totalProductAmount,
            productDiscountAmount,
            couponDiscountAmount,
            pointDiscountAmount,
            totalDiscountAmount,
            deliveryTipAmount,
            cupDepositAmount,
            finalAmount,
            deliveryDestination,
            schedule,
            memberCouponId,
            usedPoint,
            earnedPoint,
            deleted,
            createdAt,
            updatedAt
        );
    }

    public Long getId() {
        return this.id;
    }

    public MemberId getMemberId() {
        return this.memberId;
    }

    public ShopId getShopId() {
        return this.shopId;
    }

    public String getOrderNumber() {
        return this.orderNumber;
    }

    public OrderMethod getOrderMethod() {
        return this.orderMethod;
    }

    public OrderStatus getOrderStatus() {
        return this.orderStatus;
    }

    public String getOrdererName() {
        return this.ordererName;
    }

    public String getOrdererPhone() {
        return this.ordererPhone;
    }

    public String getOrdererEmail() {
        return this.ordererEmail;
    }

    public int getTotalProductAmount() {
        return this.totalProductAmount;
    }

    public int getProductDiscountAmount() {
        return this.productDiscountAmount;
    }

    public int getCouponDiscountAmount() {
        return this.couponDiscountAmount;
    }

    public int getPointDiscountAmount() {
        return this.pointDiscountAmount;
    }

    public int getTotalDiscountAmount() {
        return this.totalDiscountAmount;
    }

    public int getDeliveryTipAmount() {
        return this.deliveryTipAmount;
    }

    public int getFinalAmount() {
        return this.finalAmount;
    }

    public int getCupDepositAmount() {
        return this.cupDepositAmount;
    }

    public OrderDeliveryDestination getDeliveryDestination() {
        return this.deliveryDestination;
    }

    public OrderSchedule getSchedule() {
        return this.schedule;
    }

    public MemberCouponId getMemberCouponId() {
        return this.memberCouponId;
    }

    public int getUsedPoint() {
        return this.usedPoint;
    }

    public int getEarnedPoint() {
        return this.earnedPoint;
    }

    public boolean isDeleted() {
        return this.deleted;
    }

    public LocalDateTime getCreatedAt() {
        return this.createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return this.updatedAt;
    }

    public OrderId getOrderId() {
        return OrderId.of(this.id);
    }

    public void validateOwnership(MemberId memberId) {
        if (!this.memberId.equals(memberId)) {
            throw new DomainException(DomainErrorCode.ORDER_ACCESS_DENIED);
        }
    }

    public void confirm() {
        transitionTo(OrderStatus.CONFIRMED);
    }

    public void cancel() {
        transitionTo(OrderStatus.CANCELLED);
    }

    public void changeStatus(OrderStatus status) {
        transitionTo(status);
    }

    public void validateCancellable() {
        if (!this.orderStatus.canTransitionTo(OrderStatus.CANCELLED)) {
            throw new DomainException(resolveTransitionErrorCode());
        }
    }

    private void transitionTo(OrderStatus target) {
        if (this.orderStatus.canTransitionTo(target)) {
            this.orderStatus = target;
            return;
        }
        throw new DomainException(resolveTransitionErrorCode());
    }

    private DomainErrorCode resolveTransitionErrorCode() {
        return switch (this.orderStatus) {
            case CANCELLED -> DomainErrorCode.ORDER_ALREADY_CANCELLED;
            case COMPLETED -> DomainErrorCode.ORDER_ALREADY_COMPLETED;
            case PREPARING -> DomainErrorCode.ORDER_ALREADY_PREPARING;
            case PENDING, CONFIRMED -> DomainErrorCode.ORDER_INVALID_STATUS_TRANSITION;
        };
    }

    public void delete() {
        if (this.orderStatus != OrderStatus.CANCELLED) {
            throw new DomainException(DomainErrorCode.ORDER_NOT_DELETABLE);
        }
        this.deleted = true;
    }

    public void updateAmounts(
        int totalProductAmount,
        int productDiscountAmount,
        int couponDiscountAmount,
        int pointDiscountAmount,
        int totalDiscountAmount,
        int deliveryTipAmount,
        int cupDepositAmount,
        int finalAmount,
        OrderDeliveryDestination deliveryDestination,
        OrderSchedule schedule,
        MemberCouponId memberCouponId,
        int usedPoint
    ) {
        validateAmountConsistency(
            totalProductAmount,
            productDiscountAmount,
            couponDiscountAmount,
            pointDiscountAmount,
            totalDiscountAmount,
            deliveryTipAmount,
            cupDepositAmount,
            finalAmount,
            usedPoint
        );

        this.totalProductAmount = totalProductAmount;
        this.productDiscountAmount = productDiscountAmount;
        this.couponDiscountAmount = couponDiscountAmount;
        this.pointDiscountAmount = pointDiscountAmount;
        this.totalDiscountAmount = totalDiscountAmount;
        this.deliveryTipAmount = deliveryTipAmount;
        this.cupDepositAmount = cupDepositAmount;
        this.finalAmount = finalAmount;
        this.deliveryDestination = deliveryDestination != null ? deliveryDestination : OrderDeliveryDestination.none();
        this.schedule = schedule != null ? schedule : OrderSchedule.none();
        this.memberCouponId = memberCouponId;
        this.usedPoint = usedPoint;
    }

    private static void validateAmountConsistency(
        int totalProductAmount,
        int productDiscountAmount,
        int couponDiscountAmount,
        int pointDiscountAmount,
        int totalDiscountAmount,
        int deliveryTipAmount,
        int cupDepositAmount,
        int finalAmount,
        int usedPoint
    ) {
        if (totalProductAmount < 0 || productDiscountAmount < 0 || couponDiscountAmount < 0
            || pointDiscountAmount < 0 || totalDiscountAmount < 0 || deliveryTipAmount < 0
            || cupDepositAmount < 0 || finalAmount < 0 || usedPoint < 0) {
            throw new DomainException(DomainErrorCode.ORDER_AMOUNT_NEGATIVE);
        }

        int discountSum = productDiscountAmount + couponDiscountAmount + pointDiscountAmount;
        if (totalDiscountAmount != discountSum) {
            throw new DomainException(DomainErrorCode.ORDER_AMOUNT_NOT_CONSISTENT,
                DomainErrorCode.ORDER_AMOUNT_NOT_CONSISTENT.getDefaultMessage()
                    + " 총 할인: " + totalDiscountAmount + ", 항목 합: " + discountSum);
        }

        int expectedFinal = totalProductAmount - totalDiscountAmount + deliveryTipAmount + cupDepositAmount;
        if (finalAmount != expectedFinal) {
            throw new DomainException(DomainErrorCode.ORDER_AMOUNT_NOT_CONSISTENT,
                DomainErrorCode.ORDER_AMOUNT_NOT_CONSISTENT.getDefaultMessage()
                    + " 결제 금액: " + finalAmount
                    + ", 상품 금액 - 총 할인 + 배달팁 + 보증금: " + expectedFinal);
        }
    }

    public void updateEarnedPoint(int earnedPoint) {
        this.earnedPoint = earnedPoint;
    }
}
