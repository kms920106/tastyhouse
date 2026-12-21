package com.tastyhouse.webapi.integration.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.OrderCreateBody;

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

    private long memberId;
    private long shopId;
    private long productId;
    private long memberCouponId;
    private OrderCreateBody validBody;

    @BeforeEach
    void seedOrderableShop() {
        memberId = fixtures.insertMember("tamper-member");
        shopId = fixtures.insertShop("금액 위변조 통합 테스트 가게");
        fixtures.insertShopOrderMethod(shopId, ORDER_METHOD);
        productId = fixtures.insertProduct(shopId, "위변조 테스트 상품", PRODUCT_PRICE);
        fixtures.insertProductPrice(productId, PRODUCT_PRICE);
        memberCouponId = fixtures.insertUnusedMemberCoupon(memberId, fixtures.insertAmountCoupon("위변조 쿠폰", COUPON_DISCOUNT));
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
        return mockMvc.perform(post(ORDER_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body.toJson()));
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
