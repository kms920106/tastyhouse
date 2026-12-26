package com.tastyhouse.adminapi.integration.coupon;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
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

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.adminapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class CouponUpdateDeleteRaceIntegrationTest extends IntegrationTestSupport {

    private static final String COUPON_PATH = "/api/coupons/v1/{id}";
    private static final String ORIGINAL_NAME = "삭제 경합 원래 쿠폰";
    private static final String UPDATED_NAME = "삭제 경합 수정 쿠폰";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long couponId;
    private String bearer;

    @BeforeEach
    void seedCoupon() {
        couponId = fixtures.insertAmountCoupon(ORIGINAL_NAME, 3_000);
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("C1 삭제 대역(쿠폰 FOR UPDATE → is_deleted=1)이 미커밋인 사이 쿠폰 수정이 쿠폰 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 404 COUPON_NOT_FOUND이고, 삭제와 원래 이름이 유지된다")
    void couponUpdateIsRejectedAfterDelete() throws Exception {
        MockHttpServletResponse response = updateWhileDeleteHoldsCoupon(true);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"COUPON_NOT_FOUND\"");
        assertThat(couponDeleted()).isEqualTo(1);
        assertThat(couponName()).isEqualTo(ORIGINAL_NAME);
    }

    @Test
    @DisplayName("C2 대조: 삭제 대역이 롤백하면 잠금 대기 뒤 쿠폰 수정은 200이고, 이름이 바뀌며 쿠폰은 삭제되지 않은 채 남는다")
    void couponUpdateSucceedsAfterDeleteRollback() throws Exception {
        MockHttpServletResponse response = updateWhileDeleteHoldsCoupon(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(couponDeleted()).isZero();
        assertThat(couponName()).isEqualTo(UPDATED_NAME);
    }

    private MockHttpServletResponse updateWhileDeleteHoldsCoupon(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection deletion = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            deletion.setAutoCommit(false);
            lockCouponAndMarkDeleted(deletion);

            pending = executor.submit(this::updateCoupon);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                deletion.commit();
            } else {
                deletion.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(deletion);
            }
            deletion.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse updateCoupon() throws Exception {
        String body = """
            {"name":"%s","description":"수정 설명","discountType":"AMOUNT","discountAmount":5000,\
            "minOrderAmount":10000,"issueStartAt":"2026-01-01T00:00:00","issueEndAt":"2030-12-31T23:59:59",\
            "useStartAt":"2026-01-01T00:00:00","useEndAt":"2030-12-31T23:59:59","visible":true}
            """.formatted(UPDATED_NAME);
        return mockMvc.perform(put(COUPON_PATH, couponId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void lockCouponAndMarkDeleted(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM COUPON WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement("UPDATE COUPON SET is_deleted = 1 WHERE id = ?")) {
            lock.setLong(1, couponId);
            lock.executeQuery().close();
            update.setLong(1, couponId);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitQuietly(Future<?> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private Integer couponDeleted() {
        return jdbc.queryForObject("SELECT is_deleted FROM COUPON WHERE id = ?", Integer.class, couponId);
    }

    private String couponName() {
        return jdbc.queryForObject("SELECT name FROM COUPON WHERE id = ?", String.class, couponId);
    }
}
