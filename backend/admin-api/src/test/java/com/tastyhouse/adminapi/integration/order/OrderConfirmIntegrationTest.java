package com.tastyhouse.adminapi.integration.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderConfirmIntegrationTest extends IntegrationTestSupport {

    private static final String STATUS_PATH = "/api/orders/v1/{id}/status";
    private static final String NOT_COMPLETED_ERROR = "ORDER_CONFIRM_PAYMENT_NOT_COMPLETED";
    private static final String PG_ORDER_ID = "integration-confirm-pg-order-1";
    private static final String PG_TID = "integration-confirm-payment-key";
    private static final int PRODUCT_AMOUNT = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int FINAL_AMOUNT = PRODUCT_AMOUNT - COUPON_DISCOUNT;

    private long orderId;

    @BeforeEach
    void seedPendingOrder() {
        long memberId = fixtures.insertMember("confirm-owner");
        long shopId = fixtures.insertShop("주문 확인 통합 테스트 가게");
        long couponId = fixtures.insertAmountCoupon("주문 확인 쿠폰", COUPON_DISCOUNT);
        long memberCouponId = fixtures.insertUsedMemberCoupon(memberId, couponId);
        orderId = fixtures.insertDiscountedOrder(
            memberId, shopId, "INTEGRATION-CONFIRM-1", "PENDING",
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, 0
        );
    }

    @Test
    @DisplayName("K1 PG 결제가 대기 중인 접수 주문을 CONFIRMED로 바꾸면 409 ORDER_CONFIRM_PAYMENT_NOT_COMPLETED이고 주문·결제는 그대로다")
    void pendingPgPaymentRejectsConfirm() throws Exception {
        fixtures.insertPendingTossPayment(orderId, PG_ORDER_ID, FINAL_AMOUNT);

        confirmByAdmin()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(NOT_COMPLETED_ERROR));

        assertOrder("PENDING");
        assertPayment("PENDING");
    }

    @Test
    @DisplayName("K2 결제 행이 없는 접수 주문을 CONFIRMED로 바꾸면 409 ORDER_CONFIRM_PAYMENT_NOT_COMPLETED이고 주문은 그대로다")
    void missingPaymentRejectsConfirm() throws Exception {
        confirmByAdmin()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(NOT_COMPLETED_ERROR));

        assertOrder("PENDING");
        assertThat(paymentCount()).isZero();
    }

    @Test
    @DisplayName("K3 현장결제가 대기 중인 접수 주문을 CONFIRMED로 바꾸면 409이고 점주가 현장결제를 완료할 수 있는 상태가 유지된다")
    void pendingOnSitePaymentRejectsConfirm() throws Exception {
        fixtures.insertPendingOnSitePayment(orderId, PG_ORDER_ID, FINAL_AMOUNT);

        confirmByAdmin()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(NOT_COMPLETED_ERROR));

        assertOrder("PENDING");
        assertPayment("PENDING");
    }

    @Test
    @DisplayName("K4 결제가 완료된 접수 주문을 CONFIRMED로 바꾸면 200이고 주문이 CONFIRMED가 된다")
    void completedPaymentAllowsConfirm() throws Exception {
        fixtures.insertCompletedTossPayment(orderId, PG_TID, PG_ORDER_ID, FINAL_AMOUNT);

        confirmByAdmin()
            .andExpect(status().isOk());

        assertOrder("CONFIRMED");
        assertPayment("COMPLETED");
    }

    private ResultActions confirmByAdmin() throws Exception {
        return mockMvc.perform(patch(STATUS_PATH, orderId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.superAdmin(fixtures.seedAccountId())))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"status":"CONFIRMED"}
                """));
    }

    private void assertOrder(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private void assertPayment(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE order_id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private Integer paymentCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM PAYMENT WHERE order_id = ?", Integer.class, orderId);
    }
}
