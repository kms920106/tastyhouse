package com.tastyhouse.webapi.integration.payment;

import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.PgConfirmResults;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class PaymentApplyFailureIntegrationTest extends IntegrationTestSupport {

    private static final String CONFIRM_PATH = "/api/payments/v1/toss/confirm";
    private static final String CANCEL_PATH = "/api/payments/v1/{id}/cancel";
    private static final String PG_ORDER_ID = "integration-apply-failure-pg-order-1";
    private static final int PG_TID_COLUMN_LENGTH = 100;
    private static final String OVERSIZED_PAYMENT_KEY = "k".repeat(PG_TID_COLUMN_LENGTH + 1);
    private static final String PG_DB_MISMATCH_MARKER = "PG_DB_MISMATCH";
    private static final String PG_TID_OVERFLOW_MESSAGE = "Data too long for column 'pg_tid'";
    private static final int AMOUNT = 10_000;

    private long ownerId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedPendingPayment() {
        ownerId = fixtures.insertMember("apply-failure-owner");
        long shopId = fixtures.insertShop("승인 후 반영 실패 통합 테스트 가게");
        orderId = fixtures.insertPendingOrder(ownerId, shopId, "INTEGRATION-APPLY-FAILURE-1", AMOUNT);
        paymentId = fixtures.insertPendingCardPayment(orderId, PG_ORDER_ID, AMOUNT);
    }

    @Test
    @DisplayName("F1·F2 PG 승인 후 DB 반영이 실패하면 결제는 PG 시도가 기록된 PENDING으로 남아 대사 대상이 되고, 그 결제의 본인 취소는 PG 환불 없이 409 PAYMENT_CANCEL_UNCONFIRMED로 막힌다")
    void approvedButNotAppliedPaymentStaysReconcilableAndCannotBeCancelled(CapturedOutput output) throws Exception {
        assertThat(jdbc.queryForObject("SELECT @@sql_mode", String.class))
            .as("pg_tid 길이 초과로 반영 실패를 만들려면 MySQL strict 모드여야 한다")
            .contains("STRICT_TRANS_TABLES");
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(PgConfirmResults.approved(OVERSIZED_PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT));

        int outputBeforeConfirm = output.getAll().length();
        int confirmStatus = confirm().andReturn().getResponse().getStatus();
        String confirmOutput = output.getAll().substring(outputBeforeConfirm);

        assertThat(confirmStatus / 100).isNotEqualTo(2);
        verify(pgPaymentGatewayPort, times(1)).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertReconcilablePendingPayment();
        assertOrder("PENDING");
        assertThat(count("TOSS_PAYMENT_RECORD")).isZero();
        assertThat(countOccurrences(confirmOutput, PG_DB_MISMATCH_MARKER)).isEqualTo(1);
        assertThat(confirmOutput).contains(PG_TID_OVERFLOW_MESSAGE);

        cancel()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_CANCEL_UNCONFIRMED"));

        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any(), anyInt());
        assertReconcilablePendingPayment();
        assertOrder("PENDING");
        assertThat(count("PAYMENT_REFUND")).isZero();
        assertThat(count("PAYMENT_BENEFIT_SETTLEMENT")).isZero();
        assertThat(count("MEMBER_COUPON")).isZero();
        assertThat(count("POINT_HISTORY")).isZero();
    }

    private ResultActions confirm() throws Exception {
        String body = """
            {"paymentKey":"%s","pgOrderId":"%s","amount":%d}
            """.formatted(OVERSIZED_PAYMENT_KEY, PG_ORDER_ID, AMOUNT);
        return mockMvc.perform(post(CONFIRM_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultActions cancel() throws Exception {
        String body = """
            {"cancelReason":"고객 단순 변심"}
            """;
        return mockMvc.perform(post(CANCEL_PATH, paymentId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void assertReconcilablePendingPayment() {
        Map<String, Object> payment = jdbc.queryForMap(
            "SELECT payment_status, pg_provider, pg_attempt_token, pg_tid, reconcile_attempt_count, reconcile_next_at "
                + "FROM PAYMENT WHERE id = ?",
            paymentId);
        assertThat(payment)
            .containsEntry("payment_status", "PENDING")
            .containsEntry("pg_provider", "TOSS")
            .containsEntry("pg_tid", null)
            .containsEntry("reconcile_attempt_count", 0);
        assertThat(payment.get("pg_attempt_token")).isNotNull();
        assertThat(payment.get("reconcile_next_at")).isNotNull();
    }

    private void assertOrder(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private static int countOccurrences(String text, String token) {
        int occurrences = 0;
        int from = text.indexOf(token);
        while (from >= 0) {
            occurrences++;
            from = text.indexOf(token, from + token.length());
        }
        return occurrences;
    }
}
