package com.tastyhouse.webapi.integration.member;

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

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class MemberDeliveryAddressDefaultRaceIntegrationTest extends IntegrationTestSupport {

    private static final String DEFAULT_PATH = "/api/members/v1/me/delivery-addresses/{id}/default";
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long memberId;
    private long addressA;
    private long addressB;
    private long addressC;
    private String bearer;

    @BeforeEach
    void seedAddresses() {
        memberId = fixtures.insertMember("default-address-race-member");
        addressA = fixtures.insertMemberDeliveryAddress(memberId, null, 37.5, 127.0);
        addressB = fixtures.insertMemberDeliveryAddress(memberId, null, 37.51, 127.01);
        addressC = fixtures.insertMemberDeliveryAddress(memberId, null, 37.52, 127.02);
        jdbc.update("UPDATE MEMBER_DELIVERY_ADDRESS SET is_default = 1 WHERE id = ?", addressC);
        bearer = tokens.bearer(tokens.member(memberId));
    }

    @Test
    @DisplayName("D1 다른 기본 변경 대역(회원 FOR UPDATE → C 해제·B 지정)이 미커밋인 사이 A를 기본으로 바꾸는 요청이 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 기본 배송지는 A 하나다")
    void defaultChangeWaitingOnOtherChangeLeavesSingleDefault() throws Exception {
        MockHttpServletResponse response = changeDefaultWhileOtherChangeHoldsMember(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(defaultAddressIds()).containsExactly(addressA);
    }

    @Test
    @DisplayName("D2 대조: 다른 기본 변경 대역이 롤백하면 잠금 대기 뒤 A를 기본으로 바꾸는 요청은 200이고, C가 해제되어 기본 배송지는 A 하나다")
    void defaultChangeWaitingOnRolledBackChangeLeavesSingleDefault() throws Exception {
        MockHttpServletResponse response = changeDefaultWhileOtherChangeHoldsMember(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(defaultAddressIds()).containsExactly(addressA);
    }

    private MockHttpServletResponse changeDefaultWhileOtherChangeHoldsMember(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection otherChange = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            otherChange.setAutoCommit(false);
            lockMemberAndSwitchDefaultToB(otherChange);

            pending = executor.submit(this::changeDefaultToA);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                otherChange.commit();
            } else {
                otherChange.rollback();
            }
            finished = true;

            return pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(otherChange);
            }
            otherChange.close();
            awaitRequestQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse changeDefaultToA() throws Exception {
        return mockMvc.perform(patch(DEFAULT_PATH, addressA)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private void lockMemberAndSwitchDefaultToB(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM MEMBER WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement(
                 "UPDATE MEMBER_DELIVERY_ADDRESS SET is_default = ? WHERE id = ?")) {
            lock.setLong(1, memberId);
            lock.executeQuery().close();
            update.setInt(1, 0);
            update.setLong(2, addressC);
            assertThat(update.executeUpdate()).isEqualTo(1);
            update.setInt(1, 1);
            update.setLong(2, addressB);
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

    private List<Long> defaultAddressIds() {
        return jdbc.queryForList(
            "SELECT id FROM MEMBER_DELIVERY_ADDRESS WHERE member_id = ? AND is_default = 1 ORDER BY id",
            Long.class, memberId);
    }
}
