package com.tastyhouse.application.order.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.coupon.model.CouponUseResult;
import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.member.model.OrdererSnapshot;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.model.Order;
import com.tastyhouse.domain.order.model.OrderLineOptionAmounts;
import com.tastyhouse.domain.order.model.OrderPlacement;
import com.tastyhouse.domain.order.model.OrderPlacementItem;
import com.tastyhouse.domain.order.model.OrderPlacementItemOption;
import com.tastyhouse.domain.order.model.OrderProduct;
import com.tastyhouse.domain.order.model.OrderProductOption;
import com.tastyhouse.domain.order.model.OrderStatus;
import com.tastyhouse.domain.order.vo.OrderDeliveryDestination;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.order.vo.OrderSchedule;
import com.tastyhouse.domain.product.model.OrderLineOptionSelection;
import com.tastyhouse.domain.product.model.OrderLineSelection;
import com.tastyhouse.domain.product.model.OrderProductOptionSnapshot;
import com.tastyhouse.domain.product.model.OrderProductSnapshot;
import com.tastyhouse.domain.shared.model.OrderMethod;
import com.tastyhouse.domain.shop.model.ScheduledOrderSlot;
import com.tastyhouse.domain.shop.model.ShopDeliveryResolution;
import com.tastyhouse.domain.shop.model.ShopDeliveryTipBreakdown;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.coupon.service.CouponIssueService;
import com.tastyhouse.application.holiday.service.PublicHolidayCalendar;
import com.tastyhouse.application.member.service.MemberDeliveryAddressService;
import com.tastyhouse.application.member.service.OrdererLookupService;
import com.tastyhouse.application.order.port.out.write.OrderProductOptionSavePort;
import com.tastyhouse.application.order.port.out.write.OrderProductSavePort;
import com.tastyhouse.application.order.port.out.write.OrderSavePort;
import com.tastyhouse.application.point.service.PointLedgerService;
import com.tastyhouse.application.product.service.OrderProductValidationService;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.application.shop.service.ShopOrderContextService;

@Service
class OrderPlacementService {

    private final OrderSavePort orderSavePort;
    private final OrderProductSavePort orderProductSavePort;
    private final OrderProductOptionSavePort orderProductOptionSavePort;
    private final OrderProductValidationService orderProductValidationService;
    private final ShopOrderContextService shopOrderContextService;
    private final OrdererLookupService ordererLookupService;
    private final MemberDeliveryAddressService memberDeliveryAddressService;
    private final CouponIssueService couponIssueService;
    private final PointLedgerService pointLedgerService;
    private final PublicHolidayCalendar publicHolidayCalendar;

    public OrderPlacementService(
        OrderSavePort orderSavePort,
        OrderProductSavePort orderProductSavePort,
        OrderProductOptionSavePort orderProductOptionSavePort,
        OrderProductValidationService orderProductValidationService,
        ShopOrderContextService shopOrderContextService,
        OrdererLookupService ordererLookupService,
        MemberDeliveryAddressService memberDeliveryAddressService,
        CouponIssueService couponIssueService,
        PointLedgerService pointLedgerService,
        PublicHolidayCalendar publicHolidayCalendar
    ) {
        this.orderSavePort = orderSavePort;
        this.orderProductSavePort = orderProductSavePort;
        this.orderProductOptionSavePort = orderProductOptionSavePort;
        this.orderProductValidationService = orderProductValidationService;
        this.shopOrderContextService = shopOrderContextService;
        this.ordererLookupService = ordererLookupService;
        this.memberDeliveryAddressService = memberDeliveryAddressService;
        this.couponIssueService = couponIssueService;
        this.pointLedgerService = pointLedgerService;
        this.publicHolidayCalendar = publicHolidayCalendar;
    }

    public OrderId place(MemberId memberId, OrderPlacement placement) {
        try {
            return placeWithinIntRange(memberId, placement);
        } catch (ArithmeticException e) {
            throw new ApplicationException(WebErrorCode.ORDER_AMOUNT_OUT_OF_RANGE, e);
        }
    }

    private OrderId placeWithinIntRange(MemberId memberId, OrderPlacement placement) {
        ShopId shopId = ShopId.of(placement.shopId());
        ShopOrderContextService.OrderableShop shop = loadShop(shopId, placement);

        OrdererSnapshot orderer = ordererLookupService.findOrderer(memberId);

        Order order = Order.of(
            memberId,
            shopId,
            generateOrderNumber(),
            placement.orderMethod(),
            OrderStatus.PENDING,
            orderer.fullName(),
            orderer.phoneNumber(),
            orderer.username(),
            0, 0, 0, 0, 0, 0, 0, 0, OrderDeliveryDestination.none(), OrderSchedule.none(), null, 0, 0
        );
        Order savedOrder = orderSavePort.save(order);

        List<OrderProductSnapshot> snapshots = orderProductValidationService.validate(
            toSelections(placement), placement.orderMethod(), LocalDateTime.now());

        int totalProductAmount = 0;
        int productDiscountAmount = 0;
        int cupDepositAmount = 0;

        for (OrderProductSnapshot snapshot : snapshots) {
            OrderProduct orderProduct = OrderProduct.of(
                savedOrder.getOrderId(),
                snapshot.productId(),
                snapshot.name(),
                snapshot.priceName(),
                snapshot.representativeImageFileId(),
                snapshot.quantity(),
                snapshot.originalPrice(),
                snapshot.discountPrice(),
                0, 0, 0
            );
            OrderProduct savedOrderProduct = orderProductSavePort.save(orderProduct);

            OrderLineOptionAmounts optionAmounts = saveSelectedOptions(savedOrderProduct, snapshot);
            int totalOptionPrice = optionAmounts.totalOptionPrice();

            int quantity = snapshot.quantity();
            int itemTotal = Math.multiplyExact(Math.addExact(snapshot.effectivePrice(), totalOptionPrice), quantity);
            int itemDiscount = snapshot.discountPrice() != null
                ? Math.multiplyExact(Math.subtractExact(snapshot.originalPrice(), snapshot.discountPrice()), quantity)
                : 0;

            int itemDeposit = Math.multiplyExact(optionAmounts.totalDepositAmount(), quantity);

            int itemPersonalCupDiscount = Math.multiplyExact(
                optionAmounts.applicablePersonalCupDiscount(snapshot.effectivePrice()), quantity);

            savedOrderProduct.updatePrices(totalOptionPrice, itemTotal, itemDeposit);
            orderProductSavePort.save(savedOrderProduct);

            int itemProductAmount = Math.multiplyExact(Math.addExact(snapshot.originalPrice(), totalOptionPrice), quantity);
            totalProductAmount = Math.addExact(totalProductAmount, itemProductAmount);
            productDiscountAmount = Math.addExact(productDiscountAmount, Math.addExact(itemDiscount, itemPersonalCupDiscount));
            cupDepositAmount = Math.addExact(cupDepositAmount, itemDeposit);
        }

        int orderAmountAfterProductDiscount = Math.subtractExact(totalProductAmount, productDiscountAmount);
        shopOrderContextService.validateMinOrderAmount(
            shop, placement.orderMethod(), orderAmountAfterProductDiscount
        );

        DeliveryTipResolution deliveryTip = resolveDeliveryTip(shop, shopId, memberId, placement,
            orderAmountAfterProductDiscount);
        int deliveryTipAmount = deliveryTip.breakdown().totalTipAmount();

        OrderSchedule schedule = resolveSchedule(shop, shopId, placement);

        int couponDiscountAmount = 0;
        MemberCouponId memberCouponId = null;
        if (placement.memberCouponId() != null) {
            CouponUseResult couponResult = couponIssueService.useCoupon(
                MemberCouponId.of(placement.memberCouponId()), memberId, orderAmountAfterProductDiscount
            );
            couponDiscountAmount = couponResult.couponDiscountAmount();
            memberCouponId = MemberCouponId.of(couponResult.memberCouponId());
        }

        int pointDiscountAmount = 0;
        if (placement.usePoint() > 0) {
            int payableProductAmount = Math.subtractExact(orderAmountAfterProductDiscount, couponDiscountAmount);
            if (placement.usePoint() > payableProductAmount) {
                throw new ApplicationException(WebErrorCode.ORDER_POINT_EXCEEDS_PAYABLE_AMOUNT);
            }
            pointDiscountAmount = placement.usePoint();
            pointLedgerService.usePoints(memberId, pointDiscountAmount);
        }

        int totalDiscountAmount = Math.addExact(Math.addExact(productDiscountAmount, couponDiscountAmount), pointDiscountAmount);

        int finalAmount = Math.addExact(
            Math.addExact(Math.subtractExact(totalProductAmount, totalDiscountAmount), deliveryTipAmount),
            cupDepositAmount);

        validateAmounts(placement, totalProductAmount, totalDiscountAmount, productDiscountAmount,
            couponDiscountAmount, pointDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount);

        savedOrder.updateAmounts(totalProductAmount, productDiscountAmount, couponDiscountAmount,
            pointDiscountAmount, totalDiscountAmount, deliveryTipAmount, cupDepositAmount, finalAmount,
            deliveryTip.destination(), schedule, memberCouponId, pointDiscountAmount);
        orderSavePort.save(savedOrder);

        return savedOrder.getOrderId();
    }

    private static List<OrderLineSelection> toSelections(OrderPlacement placement) {
        List<OrderLineSelection> selections = new ArrayList<>();
        for (OrderPlacementItem item : placement.items()) {
            List<OrderLineOptionSelection> options = new ArrayList<>();
            if (item.selectedOptions() != null) {
                for (OrderPlacementItemOption selected : item.selectedOptions()) {
                    options.add(OrderLineOptionSelection.of(selected.groupId(), selected.optionId()));
                }
            }
            selections.add(OrderLineSelection.of(item.productId(), item.priceId(), item.quantity(), options));
        }
        return selections;
    }

    private DeliveryTipResolution resolveDeliveryTip(
        ShopOrderContextService.OrderableShop shop,
        ShopId shopId,
        MemberId memberId,
        OrderPlacement placement,
        int orderAmountAfterProductDiscount
    ) {
        if (placement.orderMethod() != OrderMethod.DELIVERY) {
            return new DeliveryTipResolution(OrderDeliveryDestination.none(), ShopDeliveryTipBreakdown.none());
        }

        if (placement.deliveryAddressId() == null) {
            throw new ApplicationException(WebErrorCode.ORDER_DELIVERY_ADDRESS_REQUIRED);
        }

        var address = memberDeliveryAddressService.findOwnedAddress(memberId, placement.deliveryAddressId());

        LocalDateTime orderedAt = LocalDateTime.now();
        ShopDeliveryResolution resolution = shopOrderContextService.resolveDelivery(
            shop,
            shopId,
            ShopOrderContextService.DeliveryDestinationSpec.of(
                address.getAdminDongId(), address.getLatitude(), address.getLongitude()
            ),
            placement.orderMethod(),
            orderAmountAfterProductDiscount,
            orderedAt,
            publicHolidayCalendar.isPublicHoliday(orderedAt.toLocalDate())
        );

        OrderDeliveryDestination destination = OrderDeliveryDestination.of(
            address.getAdminDongId() == null ? null : address.getAdminDongId().value(),
            address.getDetailAddress(),
            resolution.distanceMeters(),
            address.getLatitude(),
            address.getLongitude(),
            address.getLotAddress(),
            address.getRoadAddress()
        );

        return new DeliveryTipResolution(destination, resolution.tipBreakdown());
    }

    private ShopOrderContextService.OrderableShop loadShop(ShopId shopId, OrderPlacement placement) {
        if (placement.scheduledAt() == null) {
            return shopOrderContextService.loadOrderableShop(shopId, placement.orderMethod(), LocalDateTime.now());
        }
        return shopOrderContextService.loadScheduledOrderableShop(shopId, placement.orderMethod());
    }

    private OrderSchedule resolveSchedule(
        ShopOrderContextService.OrderableShop shop,
        ShopId shopId,
        OrderPlacement placement
    ) {
        if (placement.scheduledAt() == null) {
            return OrderSchedule.none();
        }

        ScheduledOrderSlot slot = shopOrderContextService.resolveScheduledSlot(
            shop, shopId, placement.orderMethod(), placement.scheduledAt(), LocalDateTime.now()
        );

        return OrderSchedule.of(slot.startAt(), slot.endAt());
    }

    private OrderLineOptionAmounts saveSelectedOptions(
        OrderProduct savedOrderProduct,
        OrderProductSnapshot snapshot
    ) {
        int totalOptionPrice = 0;
        int totalDepositAmount = 0;
        int totalPersonalCupDiscount = 0;
        for (OrderProductOptionSnapshot option : snapshot.options()) {
            orderProductOptionSavePort.save(OrderProductOption.of(
                savedOrderProduct.getOrderProductId(),
                option.optionGroupId(),
                option.optionGroupName(),
                option.optionId(),
                option.optionName(),
                option.additionalPrice(),
                option.optionGroupType(),
                option.cupCount(),
                option.depositAmount()
            ));

            totalOptionPrice = Math.addExact(totalOptionPrice, option.additionalPrice());
            totalDepositAmount = Math.addExact(totalDepositAmount, option.depositAmount());
            totalPersonalCupDiscount = Math.addExact(totalPersonalCupDiscount, option.personalCupDiscountAmount());
        }
        return new OrderLineOptionAmounts(totalOptionPrice, totalDepositAmount, totalPersonalCupDiscount);
    }

    private void validateAmounts(
        OrderPlacement placement,
        int totalProductAmount,
        int totalDiscountAmount,
        int productDiscountAmount,
        int couponDiscountAmount,
        int pointDiscountAmount,
        int deliveryTipAmount,
        int cupDepositAmount,
        int finalAmount
    ) {
        if (!placement.totalProductAmount().equals(totalProductAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_PRODUCT_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_PRODUCT_AMOUNT_MISMATCH.getDefaultMessage() + " 요청: " + placement.totalProductAmount() + ", 계산: " + totalProductAmount);
        }
        if (!placement.productDiscountAmount().equals(productDiscountAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH.getDefaultMessage() + " 요청: " + placement.productDiscountAmount() + ", 계산: " + productDiscountAmount);
        }
        if (!placement.couponDiscountAmount().equals(couponDiscountAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH.getDefaultMessage() + " 요청: " + placement.couponDiscountAmount() + ", 계산: " + couponDiscountAmount);
        }
        if (!placement.usePoint().equals(pointDiscountAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_POINT_DISCOUNT_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_POINT_DISCOUNT_AMOUNT_MISMATCH.getDefaultMessage() + " 요청: " + placement.usePoint() + ", 계산: " + pointDiscountAmount);
        }
        if (!placement.totalDiscountAmount().equals(totalDiscountAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_TOTAL_DISCOUNT_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_TOTAL_DISCOUNT_AMOUNT_MISMATCH.getDefaultMessage() + " 요청: " + placement.totalDiscountAmount() + ", 계산: " + totalDiscountAmount);
        }
        if (!placement.deliveryTipAmount().equals(deliveryTipAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_DELIVERY_TIP_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_DELIVERY_TIP_AMOUNT_MISMATCH.getDefaultMessage() + " 요청: " + placement.deliveryTipAmount() + ", 계산: " + deliveryTipAmount);
        }

        if (!orZero(placement.cupDepositAmount()).equals(cupDepositAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_CUP_DEPOSIT_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_CUP_DEPOSIT_AMOUNT_MISMATCH.getDefaultMessage()
                    + " 요청: " + placement.cupDepositAmount() + ", 계산: " + cupDepositAmount);
        }
        if (!placement.finalAmount().equals(finalAmount)) {
            throw new ApplicationException(WebErrorCode.ORDER_FINAL_AMOUNT_MISMATCH,
                WebErrorCode.ORDER_FINAL_AMOUNT_MISMATCH.getDefaultMessage() + " 요청: " + placement.finalAmount() + ", 계산: " + finalAmount);
        }
    }

    private static Integer orZero(Integer value) {
        return value != null ? value : 0;
    }

    private record DeliveryTipResolution(
        OrderDeliveryDestination destination,
        ShopDeliveryTipBreakdown breakdown
    ) {
    }

    private String generateOrderNumber() {
        String dateTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        String uuid = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
        return "ORD-" + dateTime + "-" + uuid;
    }
}
