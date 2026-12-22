package com.tastyhouse.webapi.integration.payment;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.LockWaits;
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

class PaymentConfirmWithdrawalRaceIntegrationTest extends IntegrationTestSupport {

    private static final String CONFIRM_PATH = "/api/payments/v1/toss/confirm";
    private static final String PAYMENT_KEY = "integration-withdraw-race-payment-key";
    private static final String PG_ORDER_ID = "integration-withdraw-race-pg-order-1";
    private static final String MEMBER_WITHDRAWN_ERROR = "PAYMENT_MEMBER_WITHDRAWN";
    private static final int AMOUNT = 10_000;
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long memberId;
    private long orderId;
    private long paymentId;
    private String bearer;

    @BeforeEach
    void seedPendingPayment() {
        memberId = fixtures.insertMember("withdraw-race-member");
        long shopId = fixtures.insertShop("탈퇴 경합 통합 테스트 가게");
        orderId = fixtures.insertPendingOrder(memberId, shopId, "INTEGRATION-WITHDRAW-RACE-1", AMOUNT);
        paymentId = fixtures.insertPendingCardPayment(orderId, PG_ORDER_ID, AMOUNT);
        bearer = tokens.bearer(tokens.member(memberId));
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(PgConfirmResults.approved(PAYMENT_KEY, PG_ORDER_ID, AMOUNT, AMOUNT));
    }

    @Test
    @DisplayName("R1 토큰 발급 뒤 탈퇴가 커밋된 회원이 승인을 요청하면 409 PAYMENT_MEMBER_WITHDRAWN이고 PG 호출 0회, 결제 PENDING에 승인 시도 표시(pg_provider·pg_attempt_token·reconcile_next_at)가 남지 않는다")
    void withdrawnMemberConfirmIsRejectedBeforePg() throws Exception {
        jdbc.update("UPDATE MEMBER SET member_status = 'DELETED' WHERE id = ?", memberId);

        confirm()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(MEMBER_WITHDRAWN_ERROR));

        verify(pgPaymentGatewayPort, never()).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertThat(paymentRow())
            .containsEntry("payment_status", "PENDING")
            .containsEntry("pg_provider", null)
            .containsEntry("pg_attempt_token", null)
            .containsEntry("reconcile_next_at", null);
        assertOrder("PENDING");
    }

    @Test
    @DisplayName("R2 탈퇴 대역(회원 FOR UPDATE → DELETED 갱신)이 미커밋인 사이 승인 요청이 시도 기록 단계의 회원 FOR UPDATE에서 대기(INNODB_TRX LOCK WAIT 관측)했다가 대역 커밋 뒤 409 PAYMENT_MEMBER_WITHDRAWN이고 PG 호출 0회, 결제 PENDING에 승인 시도 표시가 남지 않는다")
    void confirmWaitingOnWithdrawalLockIsRejected() throws Exception {
        MockHttpServletResponse response = confirmWhileWithdrawalHoldsMemberLock(true);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"" + MEMBER_WITHDRAWN_ERROR + "\"");
        verify(pgPaymentGatewayPort, never()).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertThat(paymentRow())
            .containsEntry("payment_status", "PENDING")
            .containsEntry("pg_provider", null)
            .containsEntry("pg_attempt_token", null)
            .containsEntry("reconcile_next_at", null);
        assertOrder("PENDING");
    }

    @Test
    @DisplayName("R3 대조: 탈퇴 대역이 회원 잠금을 쥐고 DELETED로 바꿨다가 롤백하면, 잠금 대기(LOCK WAIT 관측) 뒤 승인은 200이고 PG 호출 1회, 결제 COMPLETED·주문 CONFIRMED다")
    void confirmWaitingOnRolledBackWithdrawalSucceeds() throws Exception {
        MockHttpServletResponse response = confirmWhileWithdrawalHoldsMemberLock(false);

        assertThat(response.getStatus()).isEqualTo(200);
        verify(pgPaymentGatewayPort, times(1)).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertThat(paymentRow()).containsEntry("payment_status", "COMPLETED");
        assertOrder("CONFIRMED");
        assertThat(memberStatus()).isEqualTo("ACTIVE");
    }

    private MockHttpServletResponse confirmWhileWithdrawalHoldsMemberLock(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection withdrawal = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            withdrawal.setAutoCommit(false);
            lockMemberAndMarkDeleted(withdrawal);

            pending = executor.submit(() -> confirm().andReturn().getResponse());
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                withdrawal.commit();
            } else {
                withdrawal.rollback();
            }
            finished = true;

            return pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(withdrawal);
            }
            withdrawal.close();
            awaitRequestQuietly(pending);
            executor.shutdownNow();
        }
    }

    private void lockMemberAndMarkDeleted(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM MEMBER WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement(
                 "UPDATE MEMBER SET member_status = 'DELETED' WHERE id = ?")) {
            lock.setLong(1, memberId);
            try (ResultSet locked = lock.executeQuery()) {
                assertThat(locked.next()).isTrue();
            }
            update.setLong(1, memberId);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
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
            .header(HttpHeaders.AUTHORIZATION, bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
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

    private String memberStatus() {
        return jdbc.queryForObject("SELECT member_status FROM MEMBER WHERE id = ?", String.class, memberId);
    }
}
