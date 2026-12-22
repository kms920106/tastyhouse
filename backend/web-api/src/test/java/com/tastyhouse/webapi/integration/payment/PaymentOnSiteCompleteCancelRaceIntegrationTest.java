package com.tastyhouse.webapi.integration.payment;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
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

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class PaymentOnSiteCompleteCancelRaceIntegrationTest extends IntegrationTestSupport {

    private static final String CANCEL_PATH = "/api/payments/v1/{id}/cancel";
    private static final String CANCEL_REASON = "고객 단순 변심";
    private static final String PG_ORDER_ID = "integration-onsite-race-pg-order-1";
    private static final String EARN_REASON = "현장 현금 결제 적립 (10%)";
    private static final String RECLAIM_REASON = "결제 취소 적립금 회수";
    private static final int AMOUNT = 10_000;
    private static final int EARNED_POINT = 1_000;
    private static final int INITIAL_POINT = 0;
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long memberId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedPendingOnSitePayment() {
        memberId = fixtures.insertMember("onsite-race-member");
        long shopId = fixtures.insertShop("현장결제 완료·취소 경합 통합 테스트 가게");
        orderId = fixtures.insertPendingOrder(memberId, shopId, "INTEGRATION-ONSITE-RACE-1", AMOUNT);
        paymentId = fixtures.insertPendingOnSitePayment(orderId, PG_ORDER_ID, AMOUNT);
        fixtures.insertPoint(memberId, INITIAL_POINT);
    }

    @Test
    @DisplayName("G1 점주 완료 대역(PaymentConfirmationService#completeOnSitePayment: 결제 FOR UPDATE → 주문 FOR UPDATE → 결제 COMPLETED·주문 CONFIRMED·적립 1,000·ON_SITE_EARN 정산 COMPLETED)이 미커밋인 사이 회원이 취소하면, 취소는 applyCancellation의 결제 행 잠금에서 대기(LOCK WAIT 관측)했다가 대역 커밋 뒤 200 SUCCESS이고 결제·주문 CANCELLED, 적립 이력 1행·회수 이력 1행, 포인트 잔액은 시드 잔액 그대로(순합 0), CANCELLATION 정산 COMPLETED다")
    void cancelWaitingOnOnSiteCompleteReclaimsEarnedPoint() throws Exception {
        MockHttpServletResponse response = cancelWhileOwnerHoldsLocks(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"code\":\"SUCCESS\"");
        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any(), anyInt());
        assertThat(paymentStatus()).isEqualTo("CANCELLED");
        assertThat(orderStatus()).isEqualTo("CANCELLED");
        assertThat(pointBalance()).isEqualTo(INITIAL_POINT);
        List<Map<String, Object>> earned = earnedHistories();
        assertThat(earned).hasSize(1);
        assertThat(earned.get(0)).containsEntry("point_amount", EARNED_POINT);
        List<Map<String, Object>> reclaimed = reclaimHistories();
        assertThat(reclaimed).hasSize(1);
        assertThat(reclaimed.get(0)).containsEntry("point_amount", -EARNED_POINT);
        assertSettlement("ON_SITE_EARN", "COMPLETED");
        assertSettlement("CANCELLATION", "COMPLETED");
    }

    @Test
    @DisplayName("G1 대조: 점주 완료 대역이 PaymentConfirmationService#completeOnSitePayment와 같은 순서로 결제·주문 잠금만 쥐었다가 아무것도 바꾸지 않고 커밋하면, 잠금 대기(LOCK WAIT 관측) 뒤 회원 취소는 200 SUCCESS이고 적립이 없었으므로 회수 이력도 0행, 포인트 잔액은 시드 잔액 그대로다")
    void cancelWaitingOnUnchangedLockReclaimsNothing() throws Exception {
        MockHttpServletResponse response = cancelWhileOwnerHoldsLocks(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("\"code\":\"SUCCESS\"");
        assertThat(paymentStatus()).isEqualTo("CANCELLED");
        assertThat(orderStatus()).isEqualTo("CANCELLED");
        assertThat(pointBalance()).isEqualTo(INITIAL_POINT);
        assertThat(earnedHistories()).isEmpty();
        assertThat(reclaimHistories()).isEmpty();
        assertThat(settlementCount("ON_SITE_EARN")).isZero();
        assertSettlement("CANCELLATION", "COMPLETED");
    }

    private MockHttpServletResponse cancelWhileOwnerHoldsLocks(boolean complete) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection owner = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean committed = false;
        try {
            owner.setAutoCommit(false);
            lockPaymentThenOrder(owner);
            if (complete) {
                completeAndEarn(owner);
            }

            pending = executor.submit(() -> cancel());
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            owner.commit();
            committed = true;

            return pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!committed) {
                rollbackQuietly(owner);
            }
            owner.close();
            awaitRequestQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse cancel() throws Exception {
        String body = """
            {"cancelReason":"%s"}
            """.formatted(CANCEL_REASON);
        return mockMvc.perform(post(CANCEL_PATH, paymentId)
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void lockPaymentThenOrder(Connection connection) throws SQLException {
        try (PreparedStatement payment = connection.prepareStatement("SELECT id FROM PAYMENT WHERE id = ? FOR UPDATE");
             PreparedStatement order = connection.prepareStatement("SELECT id FROM ORDERS WHERE id = ? FOR UPDATE")) {
            payment.setLong(1, paymentId);
            try (ResultSet lockedPayment = payment.executeQuery()) {
                assertThat(lockedPayment.next()).isTrue();
            }
            order.setLong(1, orderId);
            try (ResultSet lockedOrder = order.executeQuery()) {
                assertThat(lockedOrder.next()).isTrue();
            }
        }
    }

    private void completeAndEarn(Connection connection) throws SQLException {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        try (PreparedStatement payment = connection.prepareStatement(
                 "UPDATE PAYMENT SET payment_status = 'COMPLETED', approved_at = ?, updated_at = ? "
                     + "WHERE id = ? AND payment_status = 'PENDING'");
             PreparedStatement order = connection.prepareStatement(
                 "UPDATE ORDERS SET order_status = 'CONFIRMED', earned_point = ?, updated_at = ? WHERE id = ?");
             PreparedStatement point = connection.prepareStatement(
                 "UPDATE POINT SET available_points = available_points + ?, updated_at = ? WHERE member_id = ?");
             PreparedStatement history = connection.prepareStatement(
                 "INSERT INTO POINT_HISTORY (member_id, point_type, point_amount, reason, created_at, updated_at) "
                     + "VALUES (?, 'EARNED', ?, ?, ?, ?)");
             PreparedStatement settlement = connection.prepareStatement(
                 "INSERT INTO PAYMENT_BENEFIT_SETTLEMENT (payment_id, settlement_type, status, member_id, used_point, "
                     + "earned_point, settled_at, retry_attempt_count, created_at, updated_at) "
                     + "VALUES (?, 'ON_SITE_EARN', 'COMPLETED', ?, 0, ?, ?, 0, ?, ?)")) {
            payment.setTimestamp(1, now);
            payment.setTimestamp(2, now);
            payment.setLong(3, paymentId);
            assertThat(payment.executeUpdate()).isEqualTo(1);

            order.setInt(1, EARNED_POINT);
            order.setTimestamp(2, now);
            order.setLong(3, orderId);
            assertThat(order.executeUpdate()).isEqualTo(1);

            point.setInt(1, EARNED_POINT);
            point.setTimestamp(2, now);
            point.setLong(3, memberId);
            assertThat(point.executeUpdate()).isEqualTo(1);

            history.setLong(1, memberId);
            history.setInt(2, EARNED_POINT);
            history.setString(3, EARN_REASON);
            history.setTimestamp(4, now);
            history.setTimestamp(5, now);
            assertThat(history.executeUpdate()).isEqualTo(1);

            settlement.setLong(1, paymentId);
            settlement.setLong(2, memberId);
            settlement.setInt(3, EARNED_POINT);
            settlement.setTimestamp(4, now);
            settlement.setTimestamp(5, now);
            settlement.setTimestamp(6, now);
            assertThat(settlement.executeUpdate()).isEqualTo(1);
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

    private String paymentStatus() {
        return jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, paymentId);
    }

    private String orderStatus() {
        return jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
    }

    private Integer pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private List<Map<String, Object>> earnedHistories() {
        return jdbc.queryForList(
            "SELECT point_amount, reason FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'EARNED'", memberId);
    }

    private List<Map<String, Object>> reclaimHistories() {
        return jdbc.queryForList(
            "SELECT point_amount, reason FROM POINT_HISTORY WHERE member_id = ? AND reason = ?", memberId, RECLAIM_REASON);
    }

    private int settlementCount(String settlementType) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM PAYMENT_BENEFIT_SETTLEMENT WHERE payment_id = ? AND settlement_type = ?",
            Integer.class, paymentId, settlementType);
        return count == null ? 0 : count;
    }

    private void assertSettlement(String settlementType, String expectedStatus) {
        String actual = jdbc.queryForObject(
            "SELECT status FROM PAYMENT_BENEFIT_SETTLEMENT WHERE payment_id = ? AND settlement_type = ?",
            String.class, paymentId, settlementType);
        assertThat(actual).isEqualTo(expectedStatus);
    }
}
