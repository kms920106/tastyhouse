package com.tastyhouse.ceoapi.integration.shop;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class ShopPhoneNumberPrimaryRaceIntegrationTest extends IntegrationTestSupport {

    private static final String PRIMARY_PATH = "/api/shops/v1/phone-numbers/{phoneNumberId}/primary";
    private static final String PHONE_A = "02-111-1111";
    private static final String PHONE_B = "02-222-2222";
    private static final String PHONE_C = "02-333-3333";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long phoneA;
    private long phoneB;
    private long phoneC;
    private String bearer;

    @BeforeEach
    void seedPhoneNumbers() {
        long ceoId = fixtures.insertCeo("phone-primary-race-ceo");
        shopId = fixtures.insertShop(ceoId, "대표번호 경합 테스트 가게");
        phoneA = fixtures.insertPhoneNumber(shopId, PHONE_A, false);
        phoneB = fixtures.insertPhoneNumber(shopId, PHONE_B, false);
        phoneC = fixtures.insertPhoneNumber(shopId, PHONE_C, true);
        jdbc.update("UPDATE SHOP SET phone_number = ? WHERE id = ?", PHONE_C, shopId);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("T1 다른 대표 지정 대역(가게 FOR UPDATE → C 해제·B 지정·가게 대표번호 B)이 미커밋인 사이 A 대표 지정이 가게 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 대표는 A 하나이며 가게 대표번호도 A다")
    void primaryDesignationWaitingOnOtherDesignationLeavesSinglePrimary() throws Exception {
        MockHttpServletResponse response = designateWhileOtherDesignationHoldsShop(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(primaryPhoneNumberIds()).containsExactly(phoneA);
        assertThat(shopPhoneNumber()).isEqualTo(PHONE_A);
    }

    @Test
    @DisplayName("T2 대조: 다른 대표 지정 대역이 롤백하면 잠금 대기 뒤 A 대표 지정은 200이고, C가 해제되어 대표는 A 하나이며 가게 대표번호도 A다")
    void primaryDesignationWaitingOnRolledBackDesignationLeavesSinglePrimary() throws Exception {
        MockHttpServletResponse response = designateWhileOtherDesignationHoldsShop(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(primaryPhoneNumberIds()).containsExactly(phoneA);
        assertThat(shopPhoneNumber()).isEqualTo(PHONE_A);
    }

    private MockHttpServletResponse designateWhileOtherDesignationHoldsShop(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection otherDesignation = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            otherDesignation.setAutoCommit(false);
            lockShopAndSwitchPrimaryToB(otherDesignation);

            pending = executor.submit(this::designateA);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                otherDesignation.commit();
            } else {
                otherDesignation.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(otherDesignation);
            }
            otherDesignation.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse designateA() throws Exception {
        return mockMvc.perform(patch(PRIMARY_PATH, phoneA)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private void lockShopAndSwitchPrimaryToB(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM SHOP WHERE id = ? FOR UPDATE");
             PreparedStatement updatePrimary = connection.prepareStatement(
                 "UPDATE SHOP_PHONE_NUMBER SET is_primary = ? WHERE id = ?");
             PreparedStatement updateShop = connection.prepareStatement(
                 "UPDATE SHOP SET phone_number = ? WHERE id = ?")) {
            lock.setLong(1, shopId);
            lock.executeQuery().close();
            updatePrimary.setInt(1, 0);
            updatePrimary.setLong(2, phoneC);
            assertThat(updatePrimary.executeUpdate()).isEqualTo(1);
            updatePrimary.setInt(1, 1);
            updatePrimary.setLong(2, phoneB);
            assertThat(updatePrimary.executeUpdate()).isEqualTo(1);
            updateShop.setString(1, PHONE_B);
            updateShop.setLong(2, shopId);
            assertThat(updateShop.executeUpdate()).isEqualTo(1);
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

    private List<Long> primaryPhoneNumberIds() {
        return jdbc.queryForList(
            "SELECT id FROM SHOP_PHONE_NUMBER WHERE shop_id = ? AND is_primary = 1 ORDER BY id", Long.class, shopId);
    }

    private String shopPhoneNumber() {
        return jdbc.queryForObject("SELECT phone_number FROM SHOP WHERE id = ?", String.class, shopId);
    }
}
