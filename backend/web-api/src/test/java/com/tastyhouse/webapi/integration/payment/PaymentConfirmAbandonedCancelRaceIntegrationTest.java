package com.tastyhouse.webapi.integration.payment;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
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
class PaymentConfirmAbandonedCancelRaceIntegrationTest extends IntegrationTestSupport {

    private static final String CONFIRM_PATH = "/api/payments/v1/toss/confirm";
    private static final String PAYMENT_KEY = "integration-race-payment-key";
    private static final String PG_ORDER_ID = "integration-race-pg-order-1";
    private static final String PG_DB_MISMATCH_MARKER = "PG_DB_MISMATCH";
    private static final int AMOUNT = 10_000;
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final long LOCK_WAIT_TIMEOUT_MILLIS = 10_000;
    private static final long LOCK_WAIT_POLL_MILLIS = 100;

    private long ownerId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedPendingPayment() {
        ownerId = fixtures.insertMember("race-payment-owner");
        long shopId = fixtures.insertShop("자동 취소 경합 통합 테스트 가게");
        orderId = fixtures.insertPendingOrder(ownerId, shopId, "INTEGRATION-RACE-ORDER-1", AMOUNT);
        paymentId = fixtures.insertPendingCardPayment(orderId, PG_ORDER_ID, AMOUNT);
    }

    @Test
    @DisplayName("W1 배치 대역(AbandonedOrderCancelService#cancelAbandonedOrder: 결제 FOR UPDATE → 주문 FOR UPDATE → 결제 FAILED·주문 CANCELLED)이 먼저 커밋된 뒤 승인 요청이 오면 400 PAYMENT_NOT_PENDING_APPROVAL이고 PG 호출 0회, 결제 FAILED·pg_provider NULL, 주문 CANCELLED다")
    void confirmAfterCommittedAbandonedCancelIsRejected() throws Exception {
        stubPgApproved();
        commitAbandonedCancel();

        confirm()
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_PENDING_APPROVAL"));

        verify(pgPaymentGatewayPort, never()).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertThat(paymentRow())
            .containsEntry("payment_status", "FAILED")
            .containsEntry("pg_provider", null);
        assertOrder("CANCELLED");
    }

    @Test
    @DisplayName("W2 배치 대역(AbandonedOrderCancelService#cancelAbandonedOrder의 잠금 순서·갱신 컬럼)이 결제·주문 잠금을 쥐고 미커밋인 사이 승인 요청이 recordPgAttempt의 결제 FOR UPDATE에서 대기(INNODB_TRX LOCK WAIT 관측)했다가 대역 커밋 뒤 400 PAYMENT_NOT_PENDING_APPROVAL이고 PG 호출 0회, 승인 시도 표시(pg_provider·pg_attempt_token·reconcile_next_at)가 남지 않으며 주문 CANCELLED다")
    void confirmWaitingOnAbandonedCancelLockIsRejectedWithoutAttemptMark() throws Exception {
        stubPgApproved();

        MockHttpServletResponse response = confirmWhileBatchHoldsLocks(true);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"PAYMENT_NOT_PENDING_APPROVAL\"");
        verify(pgPaymentGatewayPort, never()).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertThat(paymentRow())
            .containsEntry("payment_status", "FAILED")
            .containsEntry("pg_provider", null)
            .containsEntry("pg_attempt_token", null)
            .containsEntry("reconcile_next_at", null);
        assertOrder("CANCELLED");
    }

    @Test
    @DisplayName("W3 대조: 배치 대역이 AbandonedOrderCancelService#cancelAbandonedOrder와 같은 순서로 결제·주문 잠금만 쥐었다가 아무것도 바꾸지 않고 커밋하면, 잠금 대기(LOCK WAIT 관측) 뒤 승인은 200이고 PG 호출 1회, 결제 COMPLETED·주문 CONFIRMED다")
    void confirmWaitingOnUnchangedLockSucceeds() throws Exception {
        stubPgApproved();

        MockHttpServletResponse response = confirmWhileBatchHoldsLocks(false);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(pgPaymentGatewayPort, times(1)).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertThat(paymentRow()).containsEntry("payment_status", "COMPLETED");
        assertOrder("CONFIRMED");
    }

    @Test
    @DisplayName("W4 늦은 승인 반영 거절: PG 승인 호출 중에 다른 경로가 결제 FAILED·주문 CANCELLED를 커밋하고(배치 자동 취소는 pg_provider 재판정 때문에 이 상태를 만들지 않으므로 대역의 잠금 순서·갱신 컬럼만 빌려 씀) PG가 승인 성공을 돌려주면 400 PAYMENT_INVALID_ORDER_STATUS이고 결제 FAILED·주문 CANCELLED 그대로, 토스 거래기록 0행(반영 트랜잭션 롤백), PG_DB_MISMATCH 2회(PaymentConfirmationService#applyPgConfirmation 1회 + PgPaymentConfirmService#applyApproval catch 1회)다")
    void lateApprovalAfterAbandonedCancelIsRejectedAndFlagged(CapturedOutput output) throws Exception {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willAnswer(invocation -> {
                commitAbandonedCancel();
                return PgConfirmResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT);
            });

        int outputBeforeConfirm = output.getAll().length();
        confirm()
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_INVALID_ORDER_STATUS"));
        String confirmOutput = output.getAll().substring(outputBeforeConfirm);

        verify(pgPaymentGatewayPort, times(1)).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertThat(paymentRow()).containsEntry("payment_status", "FAILED");
        assertOrder("CANCELLED");
        assertThat(tossRecordCount()).isZero();
        assertThat(countOccurrences(confirmOutput, PG_DB_MISMATCH_MARKER)).isEqualTo(2);
    }

    private MockHttpServletResponse confirmWhileBatchHoldsLocks(boolean cancel) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection batch = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean committed = false;
        try {
            batch.setAutoCommit(false);
            lockPaymentThenOrder(batch);
            if (cancel) {
                failPaymentAndCancelOrder(batch);
            }

            pending = executor.submit(() -> confirm().andReturn().getResponse());
            awaitLockWait();
            batch.commit();
            committed = true;

            return pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!committed) {
                rollbackQuietly(batch);
            }
            batch.close();
            awaitRequestQuietly(pending);
            executor.shutdownNow();
        }
    }

    private void commitAbandonedCancel() throws SQLException {
        try (Connection batch = openAppUserConnection()) {
            boolean committed = false;
            try {
                batch.setAutoCommit(false);
                lockPaymentThenOrder(batch);
                failPaymentAndCancelOrder(batch);
                batch.commit();
                committed = true;
            } finally {
                if (!committed) {
                    rollbackQuietly(batch);
                }
            }
        }
    }

    private void lockPaymentThenOrder(Connection connection) throws SQLException {
        try (PreparedStatement payment = connection.prepareStatement("SELECT id FROM PAYMENT WHERE order_id = ? FOR UPDATE");
             PreparedStatement order = connection.prepareStatement("SELECT id FROM ORDERS WHERE id = ? FOR UPDATE")) {
            payment.setLong(1, orderId);
            try (ResultSet lockedPayment = payment.executeQuery()) {
                assertThat(lockedPayment.next()).isTrue();
            }
            order.setLong(1, orderId);
            try (ResultSet lockedOrder = order.executeQuery()) {
                assertThat(lockedOrder.next()).isTrue();
            }
        }
    }

    private void failPaymentAndCancelOrder(Connection connection) throws SQLException {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        try (PreparedStatement payment = connection.prepareStatement(
                 "UPDATE PAYMENT SET payment_status = 'FAILED', updated_at = ? WHERE id = ? AND payment_status = 'PENDING'");
             PreparedStatement order = connection.prepareStatement(
                 "UPDATE ORDERS SET order_status = 'CANCELLED', updated_at = ? WHERE id = ?")) {
            payment.setTimestamp(1, now);
            payment.setLong(2, paymentId);
            assertThat(payment.executeUpdate()).isEqualTo(1);
            order.setTimestamp(1, now);
            order.setLong(2, orderId);
            assertThat(order.executeUpdate()).isEqualTo(1);
        }
    }

    private void awaitLockWait() throws Exception {
        long deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS;
        try (Connection root = openRootConnection();
             PreparedStatement statement = root.prepareStatement(
                 "SELECT COUNT(*) FROM information_schema.INNODB_TRX WHERE trx_state = 'LOCK WAIT'"
             )) {
            while (System.currentTimeMillis() < deadline) {
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    if (resultSet.getInt(1) > 0) {
                        return;
                    }
                }
                Thread.sleep(LOCK_WAIT_POLL_MILLIS);
            }
        }
        throw new AssertionError("승인 요청이 " + LOCK_WAIT_TIMEOUT_MILLIS + "ms 안에 배치 대역의 결제 행 잠금 대기에 들어가지 않았다");
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitRequestQuietly(Future<MockHttpServletResponse> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private ResultActions confirm() throws Exception {
        String body = """
            {"paymentKey":"%s","pgOrderId":"%s","amount":%d}
            """.formatted(PAYMENT_KEY, PG_ORDER_ID, AMOUNT);
        return mockMvc.perform(post(CONFIRM_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void stubPgApproved() {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(PgConfirmResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT));
    }

    private Map<String, Object> paymentRow() {
        return jdbc.queryForMap(
            "SELECT payment_status, pg_provider, pg_attempt_token, reconcile_next_at FROM PAYMENT WHERE id = ?",
            paymentId);
    }

    private void assertOrder(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private int tossRecordCount() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM TOSS_PAYMENT_RECORD WHERE payment_id = ?", Integer.class, paymentId);
        return count == null ? 0 : count;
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
