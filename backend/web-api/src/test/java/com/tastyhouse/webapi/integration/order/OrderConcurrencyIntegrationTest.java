package com.tastyhouse.webapi.integration.order;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.order.port.in.OrderCreateCommand;
import com.tastyhouse.application.order.port.in.OrderCreateUseCase;
import com.tastyhouse.application.order.port.in.OrderLineCommand;
import com.tastyhouse.application.shared.error.ErrorResponses;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final String ORDER_PATH = "/api/orders/v1";
    private static final String ORDER_METHOD = "TAKEOUT";
    private static final int PRODUCT_PRICE = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final long TIMEOUT_SECONDS = 10;

    @Autowired
    private OrderCreateUseCase orderCreateUseCase;

    private long memberId;
    private long shopId;
    private long productId;
    private long couponX;
    private long couponY;

    @BeforeEach
    void seedOrderableShop() {
        memberId = fixtures.insertMember("order-member");
        shopId = fixtures.insertShop("주문 동시성 통합 테스트 가게");
        fixtures.insertShopOrderMethod(shopId, ORDER_METHOD);
        productId = fixtures.insertProduct(shopId, "통합 테스트 상품", PRODUCT_PRICE);
        fixtures.insertProductPrice(productId, PRODUCT_PRICE);
        couponX = fixtures.insertUnusedMemberCoupon(memberId, fixtures.insertAmountCoupon("쿠폰 X", COUPON_DISCOUNT));
        couponY = fixtures.insertUnusedMemberCoupon(memberId, fixtures.insertAmountCoupon("쿠폰 Y", COUPON_DISCOUNT));
    }

    @Test
    @DisplayName("C1 같은 쿠폰으로 주문 2건이 동시에 오면 1건만 성공하고 나머지는 COUPON_NOT_AVAILABLE이며 주문이 롤백된다")
    void sameCouponIsUsedOnce() throws Exception {
        List<Outcome> outcomes = placeConcurrently(command(couponX, 0), command(couponX, 0));

        long orderId = assertSingleSuccess(outcomes, "COUPON_NOT_AVAILABLE");
        assertOnlyOrder(orderId, couponX, 0);
        assertThat(isCouponUsed(couponX)).isTrue();
    }

    @Test
    @DisplayName("C2 잔액 1,000P로 1,000P 사용 주문 2건이 동시에 오면 1건만 성공하고 나머지는 POINT_INSUFFICIENT이며 잔액은 0이다")
    void samePointIsUsedOnce() throws Exception {
        fixtures.insertPoint(memberId, 1_000);

        List<Outcome> outcomes = placeConcurrently(command(null, 1_000), command(null, 1_000));

        long orderId = assertSingleSuccess(outcomes, "POINT_INSUFFICIENT");
        assertOnlyOrder(orderId, null, 1_000);
        assertThat(pointBalance()).isZero();
        assertThat(count("POINT_HISTORY")).isEqualTo(1);
    }

    @Test
    @DisplayName("C3 서로 다른 쿠폰과 같은 포인트로 주문 2건이 동시에 오면 교착 없이 1건만 성공하고 실패한 주문의 쿠폰은 미사용으로 남는다")
    void failedOrderRollsBackItsCoupon() throws Exception {
        fixtures.insertPoint(memberId, 1_000);

        List<Outcome> outcomes = placeConcurrently(command(couponX, 1_000), command(couponY, 1_000));

        long orderId = assertSingleSuccess(outcomes, "POINT_INSUFFICIENT");
        boolean firstSucceeded = outcomes.getFirst().failure() == null;
        long usedCoupon = firstSucceeded ? couponX : couponY;
        long restoredCoupon = firstSucceeded ? couponY : couponX;
        assertOnlyOrder(orderId, usedCoupon, 1_000);
        assertThat(isCouponUsed(usedCoupon)).isTrue();
        assertThat(isCouponUsed(restoredCoupon)).isFalse();
        assertThat(pointBalance()).isZero();
        assertThat(count("POINT_HISTORY")).isEqualTo(1);
    }

    @Test
    @DisplayName("C4 쿠폰과 500P를 쓰는 주문을 HTTP로 만들면 200과 주문 id를 받고 쿠폰 사용·잔액 500·최종 금액 8,500원이 저장된다")
    void singleHttpOrderAppliesCouponAndPoint() throws Exception {
        fixtures.insertPoint(memberId, 1_000);
        String body = """
            {"shopId":%d,"orderMethod":"%s","orderProducts":[{"productId":%d,"quantity":1}],"memberCouponId":%d,
             "usePoint":500,"totalProductAmount":10000,"totalDiscountAmount":1500,"productDiscountAmount":0,
             "couponDiscountAmount":1000,"deliveryTipAmount":0,"finalAmount":8500}
            """.formatted(shopId, ORDER_METHOD, productId, couponX);

        ResultActions response = mockMvc.perform(post(ORDER_PATH)
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().isOk());

        long orderId = onlyOrderId();
        response.andExpect(jsonPath("$.data").value(orderId));
        assertOnlyOrder(orderId, couponX, 500);
        assertThat(isCouponUsed(couponX)).isTrue();
        assertThat(pointBalance()).isEqualTo(500);
        assertThat(count("POINT_HISTORY")).isEqualTo(1);
    }

    private List<Outcome> placeConcurrently(OrderCreateCommand first, OrderCreateCommand second) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<Outcome>> futures = List.of(
                executor.submit(captureOutcome(start, first)),
                executor.submit(captureOutcome(start, second))
            );
            start.countDown();
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> future : futures) {
                outcomes.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Outcome> captureOutcome(CountDownLatch start, OrderCreateCommand command) {
        return () -> {
            start.await();
            try {
                return new Outcome(orderCreateUseCase.createOrder(command), null);
            } catch (RuntimeException e) {
                return new Outcome(null, e);
            }
        };
    }

    private OrderCreateCommand command(Long memberCouponId, int usePoint) {
        int couponDiscount = memberCouponId == null ? 0 : COUPON_DISCOUNT;
        int totalDiscount = couponDiscount + usePoint;
        return new OrderCreateCommand(
            memberId,
            shopId,
            ORDER_METHOD,
            List.of(OrderLineCommand.of(productId, null, List.of(), 1)),
            memberCouponId,
            usePoint,
            null,
            PRODUCT_PRICE,
            totalDiscount,
            0,
            couponDiscount,
            0,
            0,
            PRODUCT_PRICE - totalDiscount,
            null
        );
    }

    private long assertSingleSuccess(List<Outcome> outcomes, String expectedErrorCode) {
        List<RuntimeException> failures = outcomes.stream()
            .map(Outcome::failure)
            .filter(failure -> failure != null)
            .toList();
        assertThat(failures).singleElement().satisfies(failure ->
            assertThat(ErrorResponses.resolve(failure))
                .as("실패 예외: %s", failure)
                .hasValueSatisfying(error -> {
                    assertThat(error.code()).isEqualTo(expectedErrorCode);
                    assertThat(error.status()).isEqualTo(400);
                }));
        return outcomes.stream()
            .filter(outcome -> outcome.failure() == null)
            .map(Outcome::orderId)
            .findFirst()
            .orElseThrow();
    }

    private void assertOnlyOrder(long orderId, Long expectedCouponId, int expectedUsedPoint) {
        int couponDiscount = expectedCouponId == null ? 0 : COUPON_DISCOUNT;
        Map<String, Object> order = jdbc.queryForMap(
            "SELECT id, order_status, member_coupon_id, used_point, final_amount FROM ORDERS");
        assertThat(order)
            .containsEntry("id", orderId)
            .containsEntry("order_status", "PENDING")
            .containsEntry("member_coupon_id", expectedCouponId)
            .containsEntry("used_point", expectedUsedPoint)
            .containsEntry("final_amount", PRODUCT_PRICE - couponDiscount - expectedUsedPoint);
        assertThat(count("ORDER_PRODUCT")).isEqualTo(1);
    }

    private long onlyOrderId() {
        return jdbc.queryForObject("SELECT id FROM ORDERS", Long.class);
    }

    private boolean isCouponUsed(long memberCouponId) {
        return jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId);
    }

    private int pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private record Outcome(Long orderId, RuntimeException failure) {
    }
}
