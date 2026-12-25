package com.tastyhouse.adminapi.integration.member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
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
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.adminapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class MemberStatusWithdrawalRaceIntegrationTest extends IntegrationTestSupport {

    private static final String SUSPEND_PATH = "/api/members/v1/{id}/suspend";
    private static final String ACTIVATE_PATH = "/api/members/v1/{id}/activate";
    private static final String STATUS_CHANGE_NOT_ALLOWED_ERROR = "MEMBER_STATUS_CHANGE_NOT_ALLOWED";
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long memberId;
    private String bearer;

    @BeforeEach
    void seedMember() {
        memberId = fixtures.insertMember("status-race-member");
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("S1 탈퇴 대역(회원 FOR UPDATE → DELETED 갱신)이 미커밋인 사이 회원 정지가 회원 잠금에서 대기(LOCK WAIT 관측)했다가 대역 커밋 뒤 400 MEMBER_STATUS_CHANGE_NOT_ALLOWED이고 회원은 DELETED로 남는다")
    void suspendWaitingOnWithdrawalIsRejected() throws Exception {
        MockHttpServletResponse response = changeStatusWhileWithdrawalHoldsMemberLock(SUSPEND_PATH, true);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"" + STATUS_CHANGE_NOT_ALLOWED_ERROR + "\"");
        assertThat(memberStatus()).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("S2 SUSPENDED 회원의 탈퇴 대역이 미커밋인 사이 정지 해제가 회원 잠금에서 대기(LOCK WAIT 관측)했다가 대역 커밋 뒤 400 MEMBER_STATUS_CHANGE_NOT_ALLOWED이고 회원은 DELETED로 남는다")
    void activateWaitingOnWithdrawalIsRejected() throws Exception {
        markMemberStatus("SUSPENDED");

        MockHttpServletResponse response = changeStatusWhileWithdrawalHoldsMemberLock(ACTIVATE_PATH, true);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"" + STATUS_CHANGE_NOT_ALLOWED_ERROR + "\"");
        assertThat(memberStatus()).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("S3 대조: 탈퇴 대역이 회원 잠금을 쥐고 DELETED로 바꿨다가 롤백하면, 잠금 대기(LOCK WAIT 관측) 뒤 회원 정지는 200이고 회원은 SUSPENDED다")
    void suspendWaitingOnRolledBackWithdrawalSucceeds() throws Exception {
        MockHttpServletResponse response = changeStatusWhileWithdrawalHoldsMemberLock(SUSPEND_PATH, false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(memberStatus()).isEqualTo("SUSPENDED");
    }

    @Test
    @DisplayName("S4 대조: SUSPENDED 회원의 탈퇴 대역이 롤백하면, 잠금 대기(LOCK WAIT 관측) 뒤 정지 해제는 200이고 회원은 ACTIVE다")
    void activateWaitingOnRolledBackWithdrawalSucceeds() throws Exception {
        markMemberStatus("SUSPENDED");

        MockHttpServletResponse response = changeStatusWhileWithdrawalHoldsMemberLock(ACTIVATE_PATH, false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(memberStatus()).isEqualTo("ACTIVE");
    }

    private MockHttpServletResponse changeStatusWhileWithdrawalHoldsMemberLock(String path, boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection withdrawal = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            withdrawal.setAutoCommit(false);
            lockMemberAndMarkDeleted(withdrawal);

            pending = executor.submit(() -> changeStatus(path));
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

    private MockHttpServletResponse changeStatus(String path) throws Exception {
        return mockMvc.perform(patch(path, memberId)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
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

    private void markMemberStatus(String status) {
        jdbc.update("UPDATE MEMBER SET member_status = ? WHERE id = ?", status, memberId);
    }

    private String memberStatus() {
        return jdbc.queryForObject("SELECT member_status FROM MEMBER WHERE id = ?", String.class, memberId);
    }
}
