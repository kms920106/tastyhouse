package com.tastyhouse.adminapi.integration.order;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrderDeleteIntegrationTest extends IntegrationTestSupport {

    private static final String ORDER_PATH = "/api/orders/v1/{id}";
    private static final String NOT_DELETABLE_ERROR = "ORDER_NOT_DELETABLE";
    private static final String NOT_FOUND_ERROR = "ORDER_NOT_FOUND";
    private static final String PG_ORDER_ID = "integration-delete-pg-order-1";
    private static final String PG_TID = "integration-delete-payment-key";
    private static final int PRODUCT_AMOUNT = 20_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int FINAL_AMOUNT = PRODUCT_AMOUNT - COUPON_DISCOUNT;
    private static final long MISSING_ORDER_ID = 999_999_999L;

    private long memberId;
    private long shopId;
    private long memberCouponId;

    @BeforeEach
    void seedMemberAndShop() {
        memberId = fixtures.insertMember("delete-owner");
        shopId = fixtures.insertShop("주문 삭제 통합 테스트 가게");
        long couponId = fixtures.insertAmountCoupon("주문 삭제 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUsedMemberCoupon(memberId, couponId);
    }

    @Test
    @DisplayName("D1 결제가 완료된 CONFIRMED 주문을 삭제하면 409 ORDER_NOT_DELETABLE이고 삭제 표시·결제·PG 모두 그대로다")
    void confirmedPaidOrderRejectsDelete() throws Exception {
        long orderId = insertOrder("INTEGRATION-DELETE-1", "CONFIRMED");
        fixtures.insertCompletedTossPayment(orderId, PG_TID, PG_ORDER_ID, FINAL_AMOUNT);

        deleteByAdmin(orderId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(NOT_DELETABLE_ERROR));

        assertDeleted(orderId, false);
        assertOrderStatus(orderId, "CONFIRMED");
        assertPayment(orderId, "COMPLETED");
        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("D2 결제 행이 없는 PENDING 주문을 삭제하면 409 ORDER_NOT_DELETABLE이고 삭제 표시되지 않는다")
    void pendingOrderRejectsDelete() throws Exception {
        long orderId = insertOrder("INTEGRATION-DELETE-2", "PENDING");

        deleteByAdmin(orderId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(NOT_DELETABLE_ERROR));

        assertDeleted(orderId, false);
        assertOrderStatus(orderId, "PENDING");
    }

    @ParameterizedTest(name = "D3 {0} 주문을 삭제하면 409 ORDER_NOT_DELETABLE이다")
    @ValueSource(strings = {"PREPARING", "COMPLETED"})
    @DisplayName("D3 조리 중·완료 주문을 삭제하면 409 ORDER_NOT_DELETABLE이고 삭제 표시되지 않는다")
    void preparingOrCompletedOrderRejectsDelete(String orderStatus) throws Exception {
        long orderId = insertOrder("INTEGRATION-DELETE-3-" + orderStatus, orderStatus);

        deleteByAdmin(orderId)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(NOT_DELETABLE_ERROR));

        assertDeleted(orderId, false);
        assertOrderStatus(orderId, orderStatus);
    }

    @Test
    @DisplayName("D4 CANCELLED 주문을 삭제하면 200이고 삭제 표시된다")
    void cancelledOrderAllowsDelete() throws Exception {
        long orderId = insertOrder("INTEGRATION-DELETE-4", "CANCELLED");

        deleteByAdmin(orderId)
            .andExpect(status().isOk());

        assertDeleted(orderId, true);
        assertOrderStatus(orderId, "CANCELLED");
    }

    @Test
    @DisplayName("D5 이미 삭제한 CANCELLED 주문을 다시 삭제해도 200이고 삭제 표시가 유지된다")
    void deletingDeletedCancelledOrderIsIdempotent() throws Exception {
        long orderId = insertOrder("INTEGRATION-DELETE-5", "CANCELLED");
        deleteByAdmin(orderId)
            .andExpect(status().isOk());

        deleteByAdmin(orderId)
            .andExpect(status().isOk());

        assertDeleted(orderId, true);
    }

    @Test
    @DisplayName("D6 없는 주문을 삭제하면 404 ORDER_NOT_FOUND다")
    void missingOrderReturnsNotFound() throws Exception {
        deleteByAdmin(MISSING_ORDER_ID)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value(NOT_FOUND_ERROR));
    }

    private long insertOrder(String orderNumber, String orderStatus) {
        return fixtures.insertDiscountedOrder(
            memberId, shopId, orderNumber, orderStatus,
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, 0
        );
    }

    private ResultActions deleteByAdmin(long orderId) throws Exception {
        return mockMvc.perform(delete(ORDER_PATH, orderId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()))));
    }

    private void assertDeleted(long orderId, boolean expected) {
        Boolean actual = jdbc.queryForObject("SELECT is_deleted FROM ORDERS WHERE id = ?", Boolean.class, orderId);
        assertThat(actual).isEqualTo(expected);
    }

    private void assertOrderStatus(long orderId, String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private void assertPayment(long orderId, String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE order_id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }
}
