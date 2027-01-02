package com.tastyhouse.webapi.integration.member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.application.auth.token.MemberJwtTokenProvider;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class MemberUsernameUniqueIntegrationTest extends IntegrationTestSupport {

    private static final String SIGN_UP_PATH = "/api/auth/v1/signup";
    private static final String USERNAME = "username-race@example.com";
    private static final String PHONE_NUMBER = "01900000001";
    private static final String OTHER_PHONE_NUMBER = "01900000002";
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private MemberJwtTokenProvider memberJwtTokenProvider;

    @Test
    @DisplayName("N1 같은 아이디의 미커밋 회원 INSERT를 기다리던(LOCK WAIT 관측) 가입은 그 트랜잭션이 커밋되면 409 MEMBER_USERNAME_DUPLICATED이고 회원은 1명이다")
    void signUpWaitingOnCommittedInsertIsConflict() throws Exception {
        MockHttpServletResponse response = signUpWhileSameUsernameInsertIsUncommitted(true);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"MEMBER_USERNAME_DUPLICATED\"");
        assertThat(memberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("N2 대조: 같은 아이디의 미커밋 회원 INSERT가 롤백되면 기다리던(LOCK WAIT 관측) 가입은 201이고 회원은 1명이다")
    void signUpWaitingOnRolledBackInsertIsCreated() throws Exception {
        MockHttpServletResponse response = signUpWhileSameUsernameInsertIsUncommitted(false);

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(memberCount()).isEqualTo(1);
    }

    private MockHttpServletResponse signUpWhileSameUsernameInsertIsUncommitted(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection uncommitted = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            uncommitted.setAutoCommit(false);
            insertUncommittedMember(uncommitted);

            pending = executor.submit(this::signUp);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                uncommitted.commit();
            } else {
                uncommitted.rollback();
            }
            finished = true;

            return pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(uncommitted);
            }
            uncommitted.close();
            awaitRequestQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse signUp() throws Exception {
        String body = """
            {"username":"%s","password":"Passw0rd!","nickname":"아이디신규회원","fullName":"아이디시험","gender":"MALE",
            "birthDate":19900101,"phoneNumber":"%s","pushNotificationEnabled":false,"marketingInfoEnabled":false,
            "eventInfoEnabled":false,"smsVerifyToken":"%s","mailVerifyToken":"%s"}
            """.formatted(
            USERNAME, PHONE_NUMBER,
            memberJwtTokenProvider.createSmsVerifyToken(PHONE_NUMBER),
            memberJwtTokenProvider.createMailVerifyToken(USERNAME)
        );
        return mockMvc.perform(post(SIGN_UP_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private static void insertUncommittedMember(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO MEMBER (username, nickname, full_name, gender, phone_number, member_status, created_at, updated_at) "
                + "VALUES (?, ?, ?, 'MALE', ?, 'ACTIVE', NOW(), NOW())"
        )) {
            statement.setString(1, USERNAME);
            statement.setString(2, "username-uncommitted");
            statement.setString(3, "username-uncommitted");
            statement.setString(4, OTHER_PHONE_NUMBER);
            statement.executeUpdate();
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitRequestQuietly(Future<?> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private int memberCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM MEMBER WHERE username = ?", Integer.class, USERNAME);
    }
}
