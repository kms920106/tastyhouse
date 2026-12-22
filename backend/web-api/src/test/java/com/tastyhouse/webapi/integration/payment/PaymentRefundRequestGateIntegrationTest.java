package com.tastyhouse.webapi.integration.payment;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentRefundRequestGateIntegrationTest extends IntegrationTestSupport {

    private static final String REFUND_PATH = "/api/payments/v1/{id}/refund";
    private static final int PAYMENT_AMOUNT = 10_000;

    private long memberId;
    private long shopId;

    @BeforeEach
    void seedMemberAndShop() {
        memberId = fixtures.insertMember("refund-gate-member");
        shopId = fixtures.insertShop("환불 요청 게이트 통합 테스트 가게");
    }

    @Test
    @DisplayName("R1 결제는 완료지만 주문이 접수(CONFIRMED) 상태이면 400 PAYMENT_REFUND_ORDER_STATUS_INVALID이고 환불 요청 행이 생기지 않는다")
    void confirmedOrderRefundIsRejected() throws Exception {
        long paymentId = seedCompletedPayment("CONFIRMED");

        requestRefund(paymentId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_REFUND_ORDER_STATUS_INVALID"));

        assertThat(refundCount(paymentId)).isZero();
    }

    @Test
    @DisplayName("R2 R1의 허용 대조: 같은 완료 결제에 주문만 조리 중(PREPARING)이면 200이고 요청 금액 10,000원의 PENDING 환불 요청 1행이 생긴다")
    void preparingOrderRefundIsAccepted() throws Exception {
        long paymentId = seedCompletedPayment("PREPARING");

        requestRefund(paymentId)
            .andExpect(status().isOk());

        assertThat(refundCount(paymentId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT refund_status FROM PAYMENT_REFUND WHERE payment_id = ?", String.class, paymentId)).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject(
            "SELECT refund_amount FROM PAYMENT_REFUND WHERE payment_id = ?", Integer.class, paymentId)).isEqualTo(PAYMENT_AMOUNT);
    }

    @Test
    @DisplayName("R3 주문이 조리 중이어도 결제가 완료되지 않았으면 400 PAYMENT_NOT_COMPLETED이고 환불 요청 행이 생기지 않는다")
    void notCompletedPaymentRefundIsRejected() throws Exception {
        long orderId = fixtures.insertOrder(memberId, shopId, "REFUND-GATE-PENDING-PAYMENT", "PREPARING", PAYMENT_AMOUNT);
        long paymentId = fixtures.insertPendingCardPayment(orderId, "refund-gate-pg-order-pending", PAYMENT_AMOUNT);

        requestRefund(paymentId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_COMPLETED"));

        assertThat(refundCount(paymentId)).isZero();
    }

    private long seedCompletedPayment(String orderStatus) {
        long orderId = fixtures.insertOrder(memberId, shopId, "REFUND-GATE-" + orderStatus, orderStatus, PAYMENT_AMOUNT);
        return fixtures.insertCompletedTossPayment(
            orderId, "refund-gate-payment-key", "refund-gate-pg-order-" + orderStatus, PAYMENT_AMOUNT);
    }

    private ResultActions requestRefund(long paymentId) throws Exception {
        String body = """
            {"refundAmount":%d,"refundReason":"단순 변심"}""".formatted(PAYMENT_AMOUNT);
        return mockMvc.perform(post(REFUND_PATH, paymentId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private int refundCount(long paymentId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM PAYMENT_REFUND WHERE payment_id = ?", Integer.class, paymentId);
    }
}
