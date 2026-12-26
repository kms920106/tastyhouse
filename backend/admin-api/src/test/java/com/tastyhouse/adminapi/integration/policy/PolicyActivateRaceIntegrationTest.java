package com.tastyhouse.adminapi.integration.policy;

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

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.adminapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class PolicyActivateRaceIntegrationTest extends IntegrationTestSupport {

    private static final String CURRENT_PATH = "/api/policies/v1/{id}/current";
    private static final String POLICY_TYPE = "TERMS_OF_SERVICE";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long policyA;
    private long policyB;
    private long policyC;
    private String bearer;

    @BeforeEach
    void seedPolicies() {
        policyA = fixtures.insertPolicyDocument(POLICY_TYPE, "1.0", false);
        policyB = fixtures.insertPolicyDocument(POLICY_TYPE, "2.0", false);
        policyC = fixtures.insertPolicyDocument(POLICY_TYPE, "3.0", true);
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("P1 다른 활성화 대역(같은 종류 약관 전부 FOR UPDATE → C 해제·B 지정)이 미커밋인 사이 A 활성화가 약관 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 현재 약관은 A 하나다")
    void activationWaitingOnOtherActivationLeavesSingleCurrent() throws Exception {
        MockHttpServletResponse response = activateWhileOtherActivationHoldsPolicies(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(currentPolicyIds()).containsExactly(policyA);
    }

    @Test
    @DisplayName("P2 대조: 다른 활성화 대역이 롤백하면 잠금 대기 뒤 A 활성화는 200이고, C가 해제되어 현재 약관은 A 하나다")
    void activationWaitingOnRolledBackActivationLeavesSingleCurrent() throws Exception {
        MockHttpServletResponse response = activateWhileOtherActivationHoldsPolicies(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(currentPolicyIds()).containsExactly(policyA);
    }

    private MockHttpServletResponse activateWhileOtherActivationHoldsPolicies(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection otherActivation = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            otherActivation.setAutoCommit(false);
            lockSameTypeAndSwitchCurrentToB(otherActivation);

            pending = executor.submit(this::activateA);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                otherActivation.commit();
            } else {
                otherActivation.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(otherActivation);
            }
            otherActivation.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse activateA() throws Exception {
        return mockMvc.perform(patch(CURRENT_PATH, policyA)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private void lockSameTypeAndSwitchCurrentToB(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement(
                 "SELECT id FROM POLICY_DOCUMENT WHERE type = ? ORDER BY id FOR UPDATE");
             PreparedStatement update = connection.prepareStatement(
                 "UPDATE POLICY_DOCUMENT SET is_current = ? WHERE id = ?")) {
            lock.setString(1, POLICY_TYPE);
            lock.executeQuery().close();
            update.setInt(1, 0);
            update.setLong(2, policyC);
            assertThat(update.executeUpdate()).isEqualTo(1);
            update.setInt(1, 1);
            update.setLong(2, policyB);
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

    private List<Long> currentPolicyIds() {
        return jdbc.queryForList(
            "SELECT id FROM POLICY_DOCUMENT WHERE type = ? AND is_current = 1 ORDER BY id", Long.class, POLICY_TYPE);
    }
}
