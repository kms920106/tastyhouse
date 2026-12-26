package com.tastyhouse.ceoapi.integration.shop;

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

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class ShopCeoRevokeRaceIntegrationTest extends IntegrationTestSupport {

    private static final String MIN_ORDER_AMOUNT_PATH = "/api/shops/v1/{id}/min-order-amount";
    private static final String MIN_ORDER_AMOUNT_BODY = "{\"minOrderAmount\":15000}";
    private static final String HOLIDAY_CLOSURE_PATH = "/api/shops/v1/{id}/closed-days/holiday";
    private static final String HOLIDAY_CLOSURE_BODY = "{\"closedOnPublicHolidays\":true}";
    private static final int SEEDED_MIN_ORDER_AMOUNT = 8_000;
    private static final int CHANGED_MIN_ORDER_AMOUNT = 15_000;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long ceoId;
    private long shopId;
    private String bearer;

    @BeforeEach
    void seedShop() {
        ceoId = fixtures.insertCeo("revoke-race-ceo");
        shopId = fixtures.insertShop(ceoId, "권한 회수 경합 테스트 가게");
        jdbc.update("UPDATE SHOP SET min_order_amount = ?, is_closed_on_public_holidays = 0 WHERE id = ?",
            SEEDED_MIN_ORDER_AMOUNT, shopId);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("R1 권한 회수 대역이 미커밋인 사이 최소주문금액 저장이 가게 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 403 SHOP_ACCESS_DENIED이고, 회수와 기존 금액이 유지된다")
    void minOrderAmountUpdateIsDeniedAfterRevoke() throws Exception {
        MockHttpServletResponse response = requestWhileRevokeHoldsRow(MIN_ORDER_AMOUNT_PATH, MIN_ORDER_AMOUNT_BODY, true);

        assertAccessDenied(response);
        assertThat(shopCeoId()).isNull();
        assertThat(shopValue("min_order_amount")).isEqualTo(SEEDED_MIN_ORDER_AMOUNT);
    }

    @Test
    @DisplayName("R2 대조: 권한 회수 대역이 롤백하면 잠금 대기 뒤 200이고, 점주가 유지되며 최소주문금액이 바뀐다")
    void minOrderAmountUpdateSucceedsAfterRevokeRollback() throws Exception {
        MockHttpServletResponse response = requestWhileRevokeHoldsRow(MIN_ORDER_AMOUNT_PATH, MIN_ORDER_AMOUNT_BODY, false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(shopCeoId()).isEqualTo(ceoId);
        assertThat(shopValue("min_order_amount")).isEqualTo(CHANGED_MIN_ORDER_AMOUNT);
    }

    @Test
    @DisplayName("R3 권한 회수 대역이 미커밋인 사이 공휴일 휴무 저장이 가게 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 403 SHOP_ACCESS_DENIED이고, 회수와 기존 설정이 유지된다")
    void holidayClosureUpdateIsDeniedAfterRevoke() throws Exception {
        MockHttpServletResponse response = requestWhileRevokeHoldsRow(HOLIDAY_CLOSURE_PATH, HOLIDAY_CLOSURE_BODY, true);

        assertAccessDenied(response);
        assertThat(shopCeoId()).isNull();
        assertThat(shopValue("is_closed_on_public_holidays")).isZero();
    }

    @Test
    @DisplayName("R4 대조: 권한 회수 대역이 롤백하면 잠금 대기 뒤 200이고, 점주가 유지되며 공휴일 휴무가 켜진다")
    void holidayClosureUpdateSucceedsAfterRevokeRollback() throws Exception {
        MockHttpServletResponse response = requestWhileRevokeHoldsRow(HOLIDAY_CLOSURE_PATH, HOLIDAY_CLOSURE_BODY, false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(shopCeoId()).isEqualTo(ceoId);
        assertThat(shopValue("is_closed_on_public_holidays")).isEqualTo(1);
    }

    private MockHttpServletResponse requestWhileRevokeHoldsRow(String path, String body, boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection admin = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            admin.setAutoCommit(false);
            revokeCeo(admin);

            pending = executor.submit(() -> send(path, body));
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                admin.commit();
            } else {
                admin.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(admin);
            }
            admin.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse send(String path, String body) throws Exception {
        return mockMvc.perform(put(path, shopId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void revokeCeo(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM SHOP WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement("UPDATE SHOP SET ceo_id = NULL WHERE id = ?")) {
            lock.setLong(1, shopId);
            lock.executeQuery().close();
            update.setLong(1, shopId);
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

    private static void assertAccessDenied(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"SHOP_ACCESS_DENIED\"");
    }

    private Long shopCeoId() {
        return jdbc.queryForObject("SELECT ceo_id FROM SHOP WHERE id = ?", Long.class, shopId);
    }

    private Integer shopValue(String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM SHOP WHERE id = ?", Integer.class, shopId);
    }
}
