package com.tastyhouse.webapi.integration.member;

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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MvcResult;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class MemberUpdateWithdrawalRaceIntegrationTest extends IntegrationTestSupport {

    private static final String PROFILE_PATH = "/api/members/v1/me/profile";
    private static final String NEW_NICKNAME = "race-new-nickname";
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long memberId;
    private String bearer;

    @BeforeEach
    void seedMember() {
        memberId = fixtures.insertMember("profile-race-member");
        bearer = tokens.bearer(tokens.member(memberId));
    }

    @Test
    @DisplayName("W1 탈퇴 대역(회원 FOR UPDATE → DELETED 갱신)이 미커밋인 사이 프로필 수정이 회원 잠금에서 대기(LOCK WAIT 관측)했다가 대역 커밋 뒤 200이고, 닉네임은 바뀌되 회원은 DELETED로 남는다")
    void profileUpdateWaitingOnWithdrawalKeepsDeleted() throws Exception {
        MockHttpServletResponse response = updateProfileWhileWithdrawalHoldsMemberLock(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(memberStatus()).isEqualTo("DELETED");
        assertThat(nickname()).isEqualTo(NEW_NICKNAME);
    }

    @Test
    @DisplayName("W2 대조: 탈퇴 대역이 회원 잠금을 쥐고 DELETED로 바꿨다가 롤백하면, 잠금 대기(LOCK WAIT 관측) 뒤 프로필 수정은 200이고 회원은 ACTIVE, 닉네임이 바뀐다")
    void profileUpdateWaitingOnRolledBackWithdrawalKeepsActive() throws Exception {
        MockHttpServletResponse response = updateProfileWhileWithdrawalHoldsMemberLock(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(memberStatus()).isEqualTo("ACTIVE");
        assertThat(nickname()).isEqualTo(NEW_NICKNAME);
    }

    private MockHttpServletResponse updateProfileWhileWithdrawalHoldsMemberLock(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection withdrawal = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            withdrawal.setAutoCommit(false);
            lockMemberAndMarkDeleted(withdrawal);

            pending = executor.submit(() -> updateProfile().getResponse());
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

    private MvcResult updateProfile() throws Exception {
        String body = """
            {"nickname":"%s"}
            """.formatted(NEW_NICKNAME);
        return mockMvc.perform(put(PROFILE_PATH)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn();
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

    private String memberStatus() {
        return jdbc.queryForObject("SELECT member_status FROM MEMBER WHERE id = ?", String.class, memberId);
    }

    private String nickname() {
        return jdbc.queryForObject("SELECT nickname FROM MEMBER WHERE id = ?", String.class, memberId);
    }
}
