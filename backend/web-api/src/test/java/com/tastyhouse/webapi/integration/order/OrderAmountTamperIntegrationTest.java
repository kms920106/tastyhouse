package com.tastyhouse.webapi.integration.order;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.OrderCreateBody;
import com.tastyhouse.webapi.integration.support.OrderOptionSelection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderAmountTamperIntegrationTest extends IntegrationTestSupport {

    private static final String ORDER_PATH = "/api/orders/v1";
    private static final String ORDER_METHOD = "TAKEOUT";
    private static final int PRODUCT_PRICE = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int USE_POINT = 500;
    private static final int POINT_BALANCE = 1_000;
    private static final int TAMPER_DELTA = 1_000;
    private static final int TAMPERED_CUP_DEPOSIT = 300;
    private static final String DELIVERY_METHOD = "DELIVERY";
    private static final int BASE_TIP = 3_000;
    private static final int BASE_DISTANCE_METERS = 1_000;
    private static final String SURCHARGE_UNIT = "PER_500M";
    private static final int SURCHARGE_AMOUNT = 500;
    private static final int DISTANCE_SURCHARGE = 1_500;
    private static final int REGION_SURCHARGE = 2_000;
    private static final double SHOP_LONGITUDE = 127.0;
    private static final double DISTANCE_ADDRESS_LATITUDE = 37.52;
    private static final double REGION_ADDRESS_LATITUDE = 37.5005;
    private static final int MAX_QUANTITY = 99;
    private static final int OVER_MAX_QUANTITY = 100;
    private static final int CHEAP_PRODUCT_PRICE = 3_000;
    private static final int BIG_COUPON_DISCOUNT = 5_000;
    private static final int RICH_POINT_BALANCE = 10_000;
    private static final int OVER_PAYABLE_POINT = 5_000;
    private static final int ODD_PRODUCT_PRICE = 12_345;
    private static final int RATE_PERCENT = 10;
    private static final int FLOORED_RATE_DISCOUNT = 1_234;
    private static final int HUGE_PRODUCT_PRICE = 30_000_000;
    private static final int OPTION_PRICE = 2_000;
    private static final int OPTION_QUANTITY = 3;
    private static final int OPTION_PRODUCT_AMOUNT = (PRODUCT_PRICE + OPTION_PRICE) * OPTION_QUANTITY;
    private static final int OPTION_OMITTED_PRODUCT_AMOUNT = PRODUCT_PRICE * OPTION_QUANTITY;
    private static final int MIN_ORDER_AMOUNT = 15_000;
    private static final int DISCOUNTED_ORIGINAL_PRICE = 16_000;
    private static final int BELOW_MIN_DISCOUNT_PRICE = 14_000;
    private static final int BELOW_MIN_DELIVERY_PRICE = 13_000;
    private static final int PICKUP_PRICE = 7_000;
    private static final int DISCOUNT_ABOVE_PICKUP = 8_000;
    private static final int VALID_PRODUCT_DISCOUNT = 2_000;
    private static final int OFFSET_PRODUCT_DISCOUNT = 1_000;
    private static final int SMALL_CUP_DISCOUNT = 300;
    private static final int SMALL_CUP_QUANTITY = 3;
    private static final int DRINK_PRICE = 500;
    private static final int BIG_CUP_DISCOUNT = 1_000;
    private static final int DISTANCE_DELIVERY_TIP = BASE_TIP + DISTANCE_SURCHARGE;

    private long memberId;
    private long shopId;
    private long productId;
    private long couponId;
    private long memberCouponId;
    private OrderCreateBody validBody;

    @BeforeEach
    void seedOrderableShop() {
        memberId = fixtures.insertMember("tamper-member");
        shopId = fixtures.insertShop("금액 위변조 통합 테스트 가게");
        fixtures.insertShopOrderMethod(shopId, ORDER_METHOD);
        productId = fixtures.insertProduct(shopId, "위변조 테스트 상품", PRODUCT_PRICE);
        fixtures.insertProductPrice(productId, PRODUCT_PRICE);
        couponId = fixtures.insertAmountCoupon("위변조 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUnusedMemberCoupon(memberId, couponId);
        fixtures.insertPoint(memberId, POINT_BALANCE);
        validBody = OrderCreateBody.singleProduct(
            shopId, ORDER_METHOD, productId, PRODUCT_PRICE, memberCouponId, COUPON_DISCOUNT, USE_POINT);
    }

    @Test
    @DisplayName("M0 위변조 없는 정상 요청은 200이고 주문 1건·쿠폰 사용·포인트 차감이 반영된다")
    void validRequestIsAccepted() throws Exception {
        placeOrder(validBody)
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
        assertThat(isCouponUsed()).isTrue();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE - USE_POINT);
    }

    @Test
    @DisplayName("M1 상품 합계액을 1,000원 올려 보내면 400 ORDER_PRODUCT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedProductAmountIsRejected() throws Exception {
        assertRejected(validBody.withTotalProductAmount(validBody.totalProductAmount() + TAMPER_DELTA),
            "ORDER_PRODUCT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M2 상품 할인액을 1,000원 올려 보내면 400 ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedProductDiscountIsRejected() throws Exception {
        assertRejected(validBody.withProductDiscountAmount(validBody.productDiscountAmount() + TAMPER_DELTA),
            "ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M3 쿠폰 할인액을 1,000원 올려 보내면 400 ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedCouponDiscountIsRejected() throws Exception {
        assertRejected(validBody.withCouponDiscountAmount(validBody.couponDiscountAmount() + TAMPER_DELTA),
            "ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M4 총 할인액을 1,000원 올려 보내면 400 ORDER_TOTAL_DISCOUNT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedTotalDiscountIsRejected() throws Exception {
        assertRejected(validBody.withTotalDiscountAmount(validBody.totalDiscountAmount() + TAMPER_DELTA),
            "ORDER_TOTAL_DISCOUNT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M5 포장 주문에 배달팁 1원을 실어 보내면 400 ORDER_DELIVERY_TIP_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedDeliveryTipIsRejected() throws Exception {
        assertRejected(validBody.withDeliveryTipAmount(1), "ORDER_DELIVERY_TIP_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M6 옵션 없는 주문에 컵 보증금 300원을 실어 보내면 400 ORDER_CUP_DEPOSIT_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedCupDepositIsRejected() throws Exception {
        assertRejected(validBody.withCupDepositAmount(TAMPERED_CUP_DEPOSIT), "ORDER_CUP_DEPOSIT_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M7 최종 결제액을 1,000원 낮춰 보내면 400 ORDER_FINAL_AMOUNT_MISMATCH이고 주문·쿠폰·포인트가 모두 롤백된다")
    void tamperedFinalAmountIsRejected() throws Exception {
        assertRejected(validBody.withFinalAmount(validBody.finalAmount() - TAMPER_DELTA), "ORDER_FINAL_AMOUNT_MISMATCH");
    }

    @Test
    @DisplayName("M8 거리 할증 배달 주문에 기본팁 3,000원과 거리 할증 1,500원을 더한 배달팁 4,500원을 보내면 200이고 거리가 주문에 기록된다")
    void distanceSurchargedDeliveryIsAccepted() throws Exception {
        long addressId = seedDistanceDelivery();

        placeOrder(OrderCreateBody.delivery(shopId, productId, PRODUCT_PRICE, addressId, BASE_TIP + DISTANCE_SURCHARGE))
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
        assertThat(orderedDeliveryTip()).isEqualTo(BASE_TIP + DISTANCE_SURCHARGE);
        assertThat(jdbc.queryForObject("SELECT delivery_distance_meters FROM ORDERS", Integer.class))
            .isBetween(2_001, 2_499);
    }

    @Test
    @DisplayName("M9 거리 할증 배달 주문에 할증을 뺀 배달팁 3,000원을 보내면 400 ORDER_DELIVERY_TIP_AMOUNT_MISMATCH이고 주문이 롤백된다")
    void distanceSurchargeOmittedIsRejected() throws Exception {
        long addressId = seedDistanceDelivery();

        assertDeliveryRejected(OrderCreateBody.delivery(shopId, productId, PRODUCT_PRICE, addressId, BASE_TIP));
    }

    @Test
    @DisplayName("M10 지역 할증 배달 주문에 기본팁 3,000원과 지역 할증 2,000원을 더한 배달팁 5,000원을 보내면 200이고 행정동이 주문에 기록된다")
    void regionSurchargedDeliveryIsAccepted() throws Exception {
        long adminDongId = fixtures.insertAdminDong("1111000000", "할증동");
        long addressId = seedRegionDelivery(adminDongId);

        placeOrder(OrderCreateBody.delivery(shopId, productId, PRODUCT_PRICE, addressId, BASE_TIP + REGION_SURCHARGE))
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
        assertThat(orderedDeliveryTip()).isEqualTo(BASE_TIP + REGION_SURCHARGE);
        assertThat(jdbc.queryForObject("SELECT delivery_admin_dong_id FROM ORDERS", Long.class)).isEqualTo(adminDongId);
    }

    @Test
    @DisplayName("M11 지역 할증 배달 주문에 할증을 뺀 배달팁 3,000원을 보내면 400 ORDER_DELIVERY_TIP_AMOUNT_MISMATCH이고 주문이 롤백된다")
    void regionSurchargeOmittedIsRejected() throws Exception {
        long adminDongId = fixtures.insertAdminDong("1111000000", "할증동");
        long addressId = seedRegionDelivery(adminDongId);

        assertDeliveryRejected(OrderCreateBody.delivery(shopId, productId, PRODUCT_PRICE, addressId, BASE_TIP));
    }

    @Test
    @DisplayName("M12 수량 100으로 주문하면 400 INVALID_INPUT이고 주문이 만들어지지 않는다")
    void quantityOverMaxIsRejected() throws Exception {
        OrderCreateBody body = OrderCreateBody.singleProduct(
                shopId, ORDER_METHOD, productId, PRODUCT_PRICE * OVER_MAX_QUANTITY, null, 0, 0)
            .withQuantity(OVER_MAX_QUANTITY);

        placeOrder(body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));

        assertThat(orderCount()).isZero();
    }

    @Test
    @DisplayName("M13 수량 99로 주문하면 200이고 주문 상품 수량 99가 저장된다")
    void quantityAtMaxIsAccepted() throws Exception {
        OrderCreateBody body = OrderCreateBody.singleProduct(
                shopId, ORDER_METHOD, productId, PRODUCT_PRICE * MAX_QUANTITY, null, 0, 0)
            .withQuantity(MAX_QUANTITY);

        placeOrder(body)
            .andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT quantity FROM ORDER_PRODUCT", Integer.class)).isEqualTo(MAX_QUANTITY);
    }

    @Test
    @DisplayName("M12a 3천만 원 메뉴를 99개 주문해 금액이 int 범위를 넘으면 400 ORDER_AMOUNT_OUT_OF_RANGE이고 주문이 만들어지지 않는다")
    void overflowingAmountIsRejected() throws Exception {
        long hugeProductId = seedProduct(HUGE_PRODUCT_PRICE);
        OrderCreateBody body = OrderCreateBody.singleProduct(shopId, ORDER_METHOD, hugeProductId, 0, null, 0, 0)
            .withQuantity(MAX_QUANTITY);

        placeOrder(body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_AMOUNT_OUT_OF_RANGE"));

        assertThat(orderCount()).isZero();
    }

    @Test
    @DisplayName("M14 3,000원 메뉴에 5,000원 정액 쿠폰을 쓰고 쿠폰 할인 3,000원으로 보내면 200이고 쿠폰 할인이 3,000원으로 저장된다")
    void amountCouponIsCappedAtProductAmount() throws Exception {
        long cheapProductId = seedProduct(CHEAP_PRODUCT_PRICE);
        long bigCouponId = fixtures.insertUnusedMemberCoupon(memberId, fixtures.insertAmountCoupon("큰 정액 쿠폰", BIG_COUPON_DISCOUNT));

        placeOrder(OrderCreateBody.singleProduct(
                shopId, ORDER_METHOD, cheapProductId, CHEAP_PRODUCT_PRICE, bigCouponId, CHEAP_PRODUCT_PRICE, 0))
            .andExpect(status().isOk());

        assertThat(orderedCouponDiscount()).isEqualTo(CHEAP_PRODUCT_PRICE);
        assertThat(orderedFinalAmount()).isZero();
    }

    @Test
    @DisplayName("M15 3,000원 메뉴 배달 주문에 5,000원 정액 쿠폰을 쓰고 쿠폰 할인 5,000원으로 보내면 400 ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH이고 쿠폰이 사용되지 않는다")
    void amountCouponOverProductAmountIsRejected() throws Exception {
        long cheapProductId = seedProduct(CHEAP_PRODUCT_PRICE);
        long bigCouponId = fixtures.insertUnusedMemberCoupon(memberId, fixtures.insertAmountCoupon("큰 정액 쿠폰", BIG_COUPON_DISCOUNT));
        long addressId = seedDistanceDelivery();

        placeOrder(OrderCreateBody.deliveryWithBenefits(shopId, cheapProductId, CHEAP_PRODUCT_PRICE, addressId,
                BASE_TIP + DISTANCE_SURCHARGE, bigCouponId, BIG_COUPON_DISCOUNT, 0))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_COUPON_DISCOUNT_AMOUNT_MISMATCH"));

        assertThat(orderCount()).isZero();
        assertThat(isMemberCouponUsed(bigCouponId)).isFalse();
    }

    @Test
    @DisplayName("M16 3,000원 메뉴 배달 주문에 포인트 5,000원을 쓰면 400 ORDER_POINT_EXCEEDS_PAYABLE_AMOUNT이고 포인트 잔액·이력이 그대로다")
    void pointOverPayableAmountIsRejected() throws Exception {
        long cheapProductId = seedProduct(CHEAP_PRODUCT_PRICE);
        jdbc.update("UPDATE POINT SET available_points = ? WHERE member_id = ?", RICH_POINT_BALANCE, memberId);
        long addressId = seedDistanceDelivery();

        placeOrder(OrderCreateBody.deliveryWithBenefits(shopId, cheapProductId, CHEAP_PRODUCT_PRICE, addressId,
                BASE_TIP + DISTANCE_SURCHARGE, null, 0, OVER_PAYABLE_POINT))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_POINT_EXCEEDS_PAYABLE_AMOUNT"));

        assertThat(orderCount()).isZero();
        assertThat(pointBalance()).isEqualTo(RICH_POINT_BALANCE);
        assertThat(pointHistoryCount()).isZero();
    }

    @Test
    @DisplayName("M16a 3,000원 메뉴 배달 주문에 쿠폰 뒤 남은 금액과 같은 포인트 3,000원을 쓰면 200이고 포인트가 차감된다")
    void pointEqualToPayableAmountIsAccepted() throws Exception {
        long cheapProductId = seedProduct(CHEAP_PRODUCT_PRICE);
        jdbc.update("UPDATE POINT SET available_points = ? WHERE member_id = ?", RICH_POINT_BALANCE, memberId);
        long addressId = seedDistanceDelivery();

        placeOrder(OrderCreateBody.deliveryWithBenefits(shopId, cheapProductId, CHEAP_PRODUCT_PRICE, addressId,
                BASE_TIP + DISTANCE_SURCHARGE, null, 0, CHEAP_PRODUCT_PRICE))
            .andExpect(status().isOk());

        assertThat(pointBalance()).isEqualTo(RICH_POINT_BALANCE - CHEAP_PRODUCT_PRICE);
    }

    @Test
    @DisplayName("M16b 잔액 1,000P인 회원이 3,000원 메뉴 배달 주문에 포인트 5,000원을 쓰면 잔액 부족보다 상한 초과가 먼저 판정돼 400 ORDER_POINT_EXCEEDS_PAYABLE_AMOUNT다")
    void pointOverPayableIsJudgedBeforeInsufficientBalance() throws Exception {
        long cheapProductId = seedProduct(CHEAP_PRODUCT_PRICE);
        long addressId = seedDistanceDelivery();

        placeOrder(OrderCreateBody.deliveryWithBenefits(shopId, cheapProductId, CHEAP_PRODUCT_PRICE, addressId,
                BASE_TIP + DISTANCE_SURCHARGE, null, 0, OVER_PAYABLE_POINT))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_POINT_EXCEEDS_PAYABLE_AMOUNT"));

        assertThat(orderCount()).isZero();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE);
    }

    @Test
    @DisplayName("M17 12,345원 메뉴에 10% 정률 쿠폰을 쓰고 내림한 쿠폰 할인 1,234원으로 보내면 200이고 쿠폰 할인이 1,234원으로 저장된다")
    void rateCouponDiscountIsFloored() throws Exception {
        long oddProductId = seedProduct(ODD_PRODUCT_PRICE);
        long rateCouponId = fixtures.insertUnusedMemberCoupon(memberId, fixtures.insertRateCoupon("10% 쿠폰", RATE_PERCENT, null));

        placeOrder(OrderCreateBody.singleProduct(
                shopId, ORDER_METHOD, oddProductId, ODD_PRODUCT_PRICE, rateCouponId, FLOORED_RATE_DISCOUNT, 0))
            .andExpect(status().isOk());

        assertThat(orderedCouponDiscount()).isEqualTo(FLOORED_RATE_DISCOUNT);
    }

    @Test
    @DisplayName("M18 메뉴 10,000원에 연결된 옵션 추가금 2,000원을 골라 수량 3으로 상품 합계액 36,000원을 보내면 200이고 상품 합계액 36,000원과 주문 옵션 1행이 저장된다")
    void optionAdditionalPriceIsMultipliedByQuantity() throws Exception {
        OrderOptionSelection option = seedLinkedOption(productId);

        placeOrder(optionOrder(productId, OPTION_PRODUCT_AMOUNT, option))
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT total_product_amount FROM ORDERS", Integer.class))
            .isEqualTo(OPTION_PRODUCT_AMOUNT);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ORDER_PRODUCT_OPTION", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT total_option_price FROM ORDER_PRODUCT", Integer.class)).isEqualTo(OPTION_PRICE);
        assertThat(jdbc.queryForObject("SELECT total_price FROM ORDER_PRODUCT", Integer.class)).isEqualTo(OPTION_PRODUCT_AMOUNT);
    }

    @Test
    @DisplayName("M19 옵션 추가금을 빼고 상품 합계액 30,000원을 보내면 400 ORDER_PRODUCT_AMOUNT_MISMATCH이고 주문이 만들어지지 않는다")
    void optionAdditionalPriceOmittedIsRejected() throws Exception {
        OrderOptionSelection option = seedLinkedOption(productId);

        placeOrder(optionOrder(productId, OPTION_OMITTED_PRODUCT_AMOUNT, option))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_PRODUCT_AMOUNT_MISMATCH"));

        assertThat(orderCount()).isZero();
    }

    @Test
    @DisplayName("M20 다른 메뉴에만 연결된 옵션 묶음을 실어 주문하면 404 ORDER_OPTION_GROUP_NOT_FOUND이고 주문이 만들어지지 않는다")
    void optionGroupOfAnotherProductIsRejected() throws Exception {
        long otherProductId = seedProduct(PRODUCT_PRICE);
        OrderOptionSelection foreignOption = seedLinkedOption(otherProductId);

        placeOrder(optionOrder(productId, OPTION_PRODUCT_AMOUNT, foreignOption))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("ORDER_OPTION_GROUP_NOT_FOUND"));

        assertThat(orderCount()).isZero();
    }

    @Test
    @DisplayName("M21 정가 16,000원·할인가 14,000원 메뉴에 최소주문금액 15,000원 쿠폰을 쓰면 400 ORDER_MINIMUM_AMOUNT_NOT_MET이고 주문·쿠폰·포인트가 모두 롤백된다")
    void couponMinOrderAmountIsJudgedAfterProductDiscount() throws Exception {
        fixtures.setCouponMinOrderAmount(couponId, MIN_ORDER_AMOUNT);
        long discountedProductId = seedDiscountedProduct(BELOW_MIN_DISCOUNT_PRICE);

        assertRejected(discountedCouponOrder(discountedProductId, BELOW_MIN_DISCOUNT_PRICE), "ORDER_MINIMUM_AMOUNT_NOT_MET");
    }

    @Test
    @DisplayName("M22 M21의 허용 대조: 할인가가 쿠폰 최소주문금액과 같은 15,000원이면 200이고 쿠폰이 사용된다")
    void couponMinOrderAmountBoundaryIsAccepted() throws Exception {
        fixtures.setCouponMinOrderAmount(couponId, MIN_ORDER_AMOUNT);
        long discountedProductId = seedDiscountedProduct(MIN_ORDER_AMOUNT);

        placeOrder(discountedCouponOrder(discountedProductId, MIN_ORDER_AMOUNT))
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
        assertThat(isCouponUsed()).isTrue();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE - USE_POINT);
    }

    @Test
    @DisplayName("M23 가게 최소주문금액 15,000원에 13,000원 메뉴를 배달 주문하면 배달팁을 더한 금액이 넘어도 400 SHOP_MINIMUM_ORDER_AMOUNT_NOT_MET이고 주문이 만들어지지 않는다")
    void shopMinOrderAmountExcludesDeliveryTip() throws Exception {
        fixtures.setShopMinOrderAmount(shopId, MIN_ORDER_AMOUNT);
        long cheapProductId = seedProduct(BELOW_MIN_DELIVERY_PRICE);
        long addressId = seedDistanceDelivery();

        placeOrder(OrderCreateBody.delivery(shopId, cheapProductId, BELOW_MIN_DELIVERY_PRICE, addressId, BASE_TIP + DISTANCE_SURCHARGE))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("SHOP_MINIMUM_ORDER_AMOUNT_NOT_MET"));

        assertThat(orderCount()).isZero();
        assertThat(isCouponUsed()).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE);
        assertThat(pointHistoryCount()).isZero();
    }

    @Test
    @DisplayName("M24 M23의 허용 대조: 같은 가게에 15,000원 메뉴를 배달 주문하면 200이고 주문 1건이 생긴다")
    void shopMinOrderAmountBoundaryIsAccepted() throws Exception {
        fixtures.setShopMinOrderAmount(shopId, MIN_ORDER_AMOUNT);
        long boundaryProductId = seedProduct(MIN_ORDER_AMOUNT);
        long addressId = seedDistanceDelivery();

        placeOrder(OrderCreateBody.delivery(shopId, boundaryProductId, MIN_ORDER_AMOUNT, addressId, BASE_TIP + DISTANCE_SURCHARGE))
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("M25 M23의 면제 대조: 같은 가게·같은 13,000원 메뉴를 포장 주문하면 가게 최소주문금액이 면제돼 200이다")
    void takeoutIsExemptFromShopMinOrderAmount() throws Exception {
        fixtures.setShopMinOrderAmount(shopId, MIN_ORDER_AMOUNT);
        long cheapProductId = seedProduct(BELOW_MIN_DELIVERY_PRICE);

        placeOrder(OrderCreateBody.singleProduct(shopId, ORDER_METHOD, cheapProductId, BELOW_MIN_DELIVERY_PRICE, null, 0, 0))
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("M26 원장이 삭제된 쿠폰으로 주문하면 400 COUPON_NOT_AVAILABLE이고 주문·쿠폰·포인트가 모두 롤백된다(허용 대조 M0)")
    void deletedCouponIsRejected() throws Exception {
        fixtures.setCouponDeleted(couponId);

        assertRejected(validBody, "COUPON_NOT_AVAILABLE");
    }

    @Test
    @DisplayName("M27 사용 기간이 내일부터인 쿠폰으로 주문하면 400 COUPON_NOT_YET_USABLE이고 주문·쿠폰·포인트가 모두 롤백된다(허용 대조 M0)")
    void notYetUsableCouponIsRejected() throws Exception {
        fixtures.setCouponUseStartAt(couponId, LocalDateTime.now().plusDays(1));

        assertRejected(validBody, "COUPON_NOT_YET_USABLE");
    }

    @Test
    @DisplayName("M28 만료 일시가 어제인 회원 쿠폰으로 주문하면 400 COUPON_NOT_AVAILABLE이고 주문·쿠폰·포인트가 모두 롤백된다(허용 대조 M0)")
    void expiredMemberCouponIsRejected() throws Exception {
        fixtures.setMemberCouponExpiredAt(memberCouponId, LocalDateTime.now().minusDays(1));

        assertRejected(validBody, "COUPON_NOT_AVAILABLE");
    }

    @Test
    @DisplayName("M29 할인가 8,000원이 픽업가 7,000원보다 큰 메뉴를 할인 0원·결제 7,000원으로 포장 주문하면 200이고 주문 상품의 할인가가 비어 있다")
    void discountAbovePickupPriceIsNotApplied() throws Exception {
        long pickupProductId = seedProductWithDiscountAbovePickup();

        placeOrder(OrderCreateBody.singleProduct(shopId, ORDER_METHOD, pickupProductId, PICKUP_PRICE, null, 0, 0))
            .andExpect(status().isOk());

        assertThat(orderCount()).isEqualTo(1);
        assertThat(orderedFinalAmount()).isEqualTo(PICKUP_PRICE);
        assertThat(jdbc.queryForObject("SELECT discount_price FROM ORDER_PRODUCT", Integer.class)).isNull();
    }

    @Test
    @DisplayName("M30 M29 메뉴와 2,000원 할인 메뉴를 함께 포장 주문할 때 할인 합계 2,000원은 200이고, 음수 할인이 상쇄된 옛 합계 1,000원은 400 ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH다")
    void negativeDiscountDoesNotOffsetOtherProduct() throws Exception {
        long pickupProductId = seedProductWithDiscountAbovePickup();
        long discountedProductId = seedProduct(PRODUCT_PRICE);
        fixtures.setProductDiscountPrice(discountedProductId, PRODUCT_PRICE - VALID_PRODUCT_DISCOUNT);

        placeOrder(twoProductOrder(pickupProductId, discountedProductId, OFFSET_PRODUCT_DISCOUNT))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH"));
        assertThat(orderCount()).isZero();

        placeOrder(twoProductOrder(pickupProductId, discountedProductId, VALID_PRODUCT_DISCOUNT))
            .andExpect(status().isOk());
        assertThat(orderCount()).isEqualTo(1);
        assertThat(orderedFinalAmount()).isEqualTo(PICKUP_PRICE + PRODUCT_PRICE - VALID_PRODUCT_DISCOUNT);
    }

    @Test
    @DisplayName("M31 개인컵 할인 300원이 메뉴 금액 3,000원보다 작으면 3개 포장 주문에서 900원이 모두 할인돼 200이다")
    void personalCupDiscountBelowMenuPriceIsFullyApplied() throws Exception {
        long menuId = seedProduct(CHEAP_PRODUCT_PRICE);
        OrderOptionSelection cup = seedPersonalCupOption(menuId, SMALL_CUP_DISCOUNT);
        int totalProductAmount = CHEAP_PRODUCT_PRICE * SMALL_CUP_QUANTITY;
        int productDiscount = SMALL_CUP_DISCOUNT * SMALL_CUP_QUANTITY;

        placeOrder(personalCupTakeout(menuId, totalProductAmount, productDiscount, cup).withQuantity(SMALL_CUP_QUANTITY))
            .andExpect(status().isOk());

        assertOrderedAmounts(productDiscount, totalProductAmount - productDiscount);
    }

    @Test
    @DisplayName("M32 500원 음료에 개인컵 할인 1,000원을 고르면 할인 500원·결제 0원으로 포장 주문이 200이다")
    void personalCupDiscountIsCappedAtMenuPrice() throws Exception {
        long drinkId = seedProduct(DRINK_PRICE);
        OrderOptionSelection cup = seedPersonalCupOption(drinkId, BIG_CUP_DISCOUNT);

        placeOrder(personalCupTakeout(drinkId, DRINK_PRICE, DRINK_PRICE, cup))
            .andExpect(status().isOk());

        assertOrderedAmounts(DRINK_PRICE, 0);
    }

    @Test
    @DisplayName("M33 M32 음료와 10,000원 메뉴를 함께 포장할 때 초과 할인 1,000원은 400 ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH이고, 할인 500원·결제 10,000원은 200이다")
    void personalCupDiscountDoesNotReduceOtherProduct() throws Exception {
        long drinkId = seedProduct(DRINK_PRICE);
        OrderOptionSelection cup = seedPersonalCupOption(drinkId, BIG_CUP_DISCOUNT);

        assertProductDiscountMismatch(drinkWithMenuOrder(drinkId, cup, BIG_CUP_DISCOUNT));

        placeOrder(drinkWithMenuOrder(drinkId, cup, DRINK_PRICE))
            .andExpect(status().isOk());
        assertOrderedAmounts(DRINK_PRICE, PRODUCT_PRICE);
    }

    @Test
    @DisplayName("M34 M32 음료를 배달할 때 초과 할인 1,000원은 400 ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH이고, 할인 500원·결제 4,500원(배달팁 전액)은 200이다")
    void personalCupDiscountDoesNotReduceDeliveryTip() throws Exception {
        long drinkId = seedProduct(DRINK_PRICE);
        OrderOptionSelection cup = seedPersonalCupOption(drinkId, BIG_CUP_DISCOUNT);
        long addressId = seedDistanceDelivery();

        assertProductDiscountMismatch(personalCupDelivery(drinkId, DRINK_PRICE, BIG_CUP_DISCOUNT, addressId, cup).toJson());

        placeOrder(personalCupDelivery(drinkId, DRINK_PRICE, DRINK_PRICE, addressId, cup))
            .andExpect(status().isOk());
        assertOrderedAmounts(DRINK_PRICE, DISTANCE_DELIVERY_TIP);
    }

    @Test
    @DisplayName("M35 정가 3,000원·할인가 500원 메뉴에 개인컵 할인 1,000원을 고르면 할인가까지만 깎여, 배달의 할인 3,500원은 400이고 포장의 할인 3,000원·결제 0원은 200이다")
    void personalCupDiscountIsCappedAtDiscountedPrice() throws Exception {
        long menuId = seedProduct(CHEAP_PRODUCT_PRICE);
        fixtures.setProductDiscountPrice(menuId, DRINK_PRICE);
        OrderOptionSelection cup = seedPersonalCupOption(menuId, BIG_CUP_DISCOUNT);
        long addressId = seedDistanceDelivery();
        int uncappedDiscount = CHEAP_PRODUCT_PRICE - DRINK_PRICE + BIG_CUP_DISCOUNT;

        assertProductDiscountMismatch(
            personalCupDelivery(menuId, CHEAP_PRODUCT_PRICE, uncappedDiscount, addressId, cup).toJson());

        placeOrder(personalCupTakeout(menuId, CHEAP_PRODUCT_PRICE, CHEAP_PRODUCT_PRICE, cup))
            .andExpect(status().isOk());
        assertOrderedAmounts(CHEAP_PRODUCT_PRICE, 0);
    }

    private OrderOptionSelection seedPersonalCupOption(long linkedProductId, int personalCupDiscount) {
        long groupId = fixtures.insertCupDepositOptionGroup(linkedProductId, "일회용컵");
        long optionId = fixtures.insertPersonalCupOption(groupId, "개인컵 사용", personalCupDiscount);
        fixtures.linkOptionGroup(linkedProductId, groupId);
        return new OrderOptionSelection(groupId, optionId);
    }

    private OrderCreateBody personalCupTakeout(
        long orderedProductId, int totalProductAmount, int productDiscount, OrderOptionSelection cup
    ) {
        return OrderCreateBody.singleProduct(shopId, ORDER_METHOD, orderedProductId, totalProductAmount, null, 0, 0)
            .withProductDiscountAmount(productDiscount)
            .withTotalDiscountAmount(productDiscount)
            .withFinalAmount(totalProductAmount - productDiscount)
            .withOptions(List.of(cup));
    }

    private OrderCreateBody personalCupDelivery(
        long orderedProductId, int totalProductAmount, int productDiscount, long addressId, OrderOptionSelection cup
    ) {
        return OrderCreateBody.delivery(shopId, orderedProductId, totalProductAmount, addressId, DISTANCE_DELIVERY_TIP)
            .withProductDiscountAmount(productDiscount)
            .withTotalDiscountAmount(productDiscount)
            .withFinalAmount(totalProductAmount - productDiscount + DISTANCE_DELIVERY_TIP)
            .withOptions(List.of(cup));
    }

    private String drinkWithMenuOrder(long drinkId, OrderOptionSelection cup, int productDiscount) {
        int totalProductAmount = DRINK_PRICE + PRODUCT_PRICE;
        return """
            {"shopId":%d,"orderMethod":"%s","orderProducts":[\
            {"productId":%d,"quantity":1,"options":[{"groupId":%d,"optionId":%d}]},{"productId":%d,"quantity":1}],\
            "usePoint":0,"totalProductAmount":%d,"totalDiscountAmount":%d,"productDiscountAmount":%d,\
            "couponDiscountAmount":0,"deliveryTipAmount":0,"finalAmount":%d}"""
            .formatted(shopId, ORDER_METHOD, drinkId, cup.groupId(), cup.optionId(), productId, totalProductAmount,
                productDiscount, productDiscount, totalProductAmount - productDiscount);
    }

    private void assertProductDiscountMismatch(String json) throws Exception {
        placeOrder(json)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_PRODUCT_DISCOUNT_AMOUNT_MISMATCH"));

        assertThat(orderCount()).isZero();
    }

    private void assertOrderedAmounts(int productDiscount, int finalAmount) {
        assertThat(orderCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT product_discount_amount FROM ORDERS", Integer.class)).isEqualTo(productDiscount);
        assertThat(orderedFinalAmount()).isEqualTo(finalAmount);
    }

    private long seedProductWithDiscountAbovePickup() {
        long id = seedProduct(PRODUCT_PRICE);
        fixtures.setProductDiscountPrice(id, DISCOUNT_ABOVE_PICKUP);
        jdbc.update("UPDATE PRODUCT_PRICE SET pickup_price = ? WHERE product_id = ?", PICKUP_PRICE, id);
        return id;
    }

    private String twoProductOrder(long firstProductId, long secondProductId, int productDiscount) {
        int totalProductAmount = PICKUP_PRICE + PRODUCT_PRICE;
        return """
            {"shopId":%d,"orderMethod":"%s","orderProducts":[{"productId":%d,"quantity":1},{"productId":%d,"quantity":1}],\
            "usePoint":0,"totalProductAmount":%d,"totalDiscountAmount":%d,"productDiscountAmount":%d,\
            "couponDiscountAmount":0,"deliveryTipAmount":0,"finalAmount":%d}"""
            .formatted(shopId, ORDER_METHOD, firstProductId, secondProductId, totalProductAmount,
                productDiscount, productDiscount, totalProductAmount - productDiscount);
    }

    private long seedDiscountedProduct(int discountPrice) {
        long id = seedProduct(DISCOUNTED_ORIGINAL_PRICE);
        fixtures.setProductDiscountPrice(id, discountPrice);
        return id;
    }

    private OrderCreateBody discountedCouponOrder(long discountedProductId, int discountPrice) {
        int productDiscount = DISCOUNTED_ORIGINAL_PRICE - discountPrice;
        int totalDiscount = productDiscount + COUPON_DISCOUNT + USE_POINT;
        return OrderCreateBody.singleProduct(
                shopId, ORDER_METHOD, discountedProductId, DISCOUNTED_ORIGINAL_PRICE, memberCouponId, COUPON_DISCOUNT, USE_POINT)
            .withProductDiscountAmount(productDiscount)
            .withTotalDiscountAmount(totalDiscount)
            .withFinalAmount(DISCOUNTED_ORIGINAL_PRICE - totalDiscount);
    }

    private OrderOptionSelection seedLinkedOption(long linkedProductId) {
        long groupId = fixtures.insertOptionGroup(linkedProductId, "사이즈");
        long optionId = fixtures.insertOption(groupId, "곱빼기", OPTION_PRICE);
        fixtures.linkOptionGroup(linkedProductId, groupId);
        return new OrderOptionSelection(groupId, optionId);
    }

    private OrderCreateBody optionOrder(long orderedProductId, int totalProductAmount, OrderOptionSelection option) {
        return OrderCreateBody.singleProduct(shopId, ORDER_METHOD, orderedProductId, totalProductAmount, null, 0, 0)
            .withQuantity(OPTION_QUANTITY)
            .withOptions(List.of(option));
    }

    private long seedProduct(int price) {
        long id = fixtures.insertProduct(shopId, "금액 경계 테스트 상품 " + price, price);
        fixtures.insertProductPrice(id, price);
        return id;
    }

    private int orderedCouponDiscount() {
        return jdbc.queryForObject("SELECT coupon_discount_amount FROM ORDERS", Integer.class);
    }

    private int orderedFinalAmount() {
        return jdbc.queryForObject("SELECT final_amount FROM ORDERS", Integer.class);
    }

    private boolean isMemberCouponUsed(long id) {
        return jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, id);
    }

    private long seedDistanceDelivery() {
        fixtures.insertShopOrderMethod(shopId, DELIVERY_METHOD);
        fixtures.insertDeliveryTipTier(shopId, 0, 0, BASE_TIP);
        fixtures.insertDistanceTipSetting(shopId, BASE_DISTANCE_METERS, SURCHARGE_UNIT, SURCHARGE_AMOUNT);
        return fixtures.insertMemberDeliveryAddress(memberId, null, DISTANCE_ADDRESS_LATITUDE, SHOP_LONGITUDE);
    }

    private long seedRegionDelivery(long adminDongId) {
        fixtures.insertShopOrderMethod(shopId, DELIVERY_METHOD);
        fixtures.insertDeliveryTipTier(shopId, 0, 0, BASE_TIP);
        fixtures.insertShopDeliveryArea(shopId, adminDongId);
        fixtures.insertRegionTipSetting(shopId);
        fixtures.insertRegionTip(shopId, adminDongId, REGION_SURCHARGE);
        return fixtures.insertMemberDeliveryAddress(memberId, adminDongId, REGION_ADDRESS_LATITUDE, SHOP_LONGITUDE);
    }

    private void assertDeliveryRejected(OrderCreateBody body) throws Exception {
        placeOrder(body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("ORDER_DELIVERY_TIP_AMOUNT_MISMATCH"));

        assertThat(orderCount()).isZero();
    }

    private void assertRejected(OrderCreateBody tamperedBody, String expectedErrorCode) throws Exception {
        placeOrder(tamperedBody)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value(expectedErrorCode));

        assertThat(orderCount()).isZero();
        assertThat(isCouponUsed()).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE);
        assertThat(pointHistoryCount()).isZero();
    }

    private ResultActions placeOrder(OrderCreateBody body) throws Exception {
        return placeOrder(body.toJson());
    }

    private ResultActions placeOrder(String json) throws Exception {
        return mockMvc.perform(post(ORDER_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
    }

    private int orderCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ORDERS", Integer.class);
    }

    private int orderedDeliveryTip() {
        return jdbc.queryForObject("SELECT delivery_tip_amount FROM ORDERS", Integer.class);
    }

    private int pointHistoryCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM POINT_HISTORY", Integer.class);
    }

    private boolean isCouponUsed() {
        return jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId);
    }

    private int pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }
}
