package com.tastyhouse.webapi.integration.member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.application.auth.token.MemberJwtTokenProvider;
import com.tastyhouse.application.member.port.in.MemberPersonalInfoUpdateCommand;
import com.tastyhouse.application.member.port.in.MemberPersonalInfoUpdateUseCase;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class MemberPhoneUniqueIntegrationTest extends IntegrationTestSupport {

    private static final String SIGN_UP_PATH = "/api/auth/v1/signup";
    private static final String UNIQUE_KEY = "uk_member_phone_number_active";
    private static final String INSERT_MEMBER_SQL =
        "INSERT INTO MEMBER (username, nickname, full_name, gender, phone_number, member_status, created_at, updated_at) "
            + "VALUES (?, ?, ?, 'MALE', ?, ?, NOW(), NOW())";
    private static final String PHONE_NUMBER = "01900000001";
    private static final String OTHER_PHONE_NUMBER = "01900000002";
    private static final String NEW_USERNAME = "phone-new@example.com";
    private static final String NEW_NICKNAME = "번호신규회원";
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private MemberJwtTokenProvider memberJwtTokenProvider;

    @Autowired
    private MemberPersonalInfoUpdateUseCase memberPersonalInfoUpdateUseCase;

    @ParameterizedTest(name = "기존 회원 상태 {0}")
    @ValueSource(strings = {"ACTIVE", "SUSPENDED"})
    @DisplayName("U1 활성·정지 회원과 같은 번호의 회원을 직접 INSERT하면 uk_member_phone_number_active 위반이고 회원은 그대로 1명이다")
    void insertingSamePhoneNumberIsRejected(String existingStatus) {
        insertMember("phone-existing", existingStatus);

        assertThatThrownBy(() -> insertMember("phone-duplicate", "ACTIVE"))
            .isInstanceOf(DuplicateKeyException.class)
            .hasMessageContaining(UNIQUE_KEY);

        assertThat(memberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("U2 대조: 탈퇴 회원 2명과 활성 회원 1명은 같은 번호로 모두 저장된다")
    void withdrawnMembersMayShareActivePhoneNumber() {
        insertMember("phone-withdrawn-1", "DELETED");
        insertMember("phone-withdrawn-2", "DELETED");
        insertMember("phone-active", "ACTIVE");

        assertThat(memberCount()).isEqualTo(3);
        assertThat(activeMemberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("S1 활성 회원이 쓰는 번호로 가입하면 409 MEMBER_PHONE_ALREADY_REGISTERED이고 회원은 늘지 않는다")
    void signUpWithActivePhoneNumberIsConflict() throws Exception {
        insertMember("phone-existing", "ACTIVE");

        assertPhoneConflict(signUp());
        assertThat(memberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("S2 대조: 탈퇴 회원이 쓰던 번호로 가입하면 201이고 활성 회원은 1명이다")
    void signUpWithWithdrawnPhoneNumberIsCreated() throws Exception {
        insertMember("phone-withdrawn", "DELETED");

        assertThat(signUp().getStatus()).isEqualTo(201);
        assertThat(activeMemberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("S3 같은 번호의 미커밋 회원 INSERT를 기다리던(LOCK WAIT 관측) 가입은 그 트랜잭션이 커밋되면 409 MEMBER_PHONE_ALREADY_REGISTERED이고 활성 회원은 1명이다")
    void signUpWaitingOnCommittedInsertIsConflict() throws Exception {
        MockHttpServletResponse response = callWhileSamePhoneInsertIsUncommitted(this::signUp, true);

        assertPhoneConflict(response);
        assertThat(activeMemberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("S4 대조: 같은 번호의 미커밋 회원 INSERT가 롤백되면 기다리던(LOCK WAIT 관측) 가입은 201이고 활성 회원은 1명이다")
    void signUpWaitingOnRolledBackInsertIsCreated() throws Exception {
        MockHttpServletResponse response = callWhileSamePhoneInsertIsUncommitted(this::signUp, false);

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(activeMemberCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("P1 다른 회원이 쓰는 번호로 개인정보를 수정하면 MEMBER_PHONE_ALREADY_REGISTERED이고 내 번호는 그대로다")
    void updatingToOtherMembersPhoneNumberIsConflict() {
        insertMember("phone-owner", "ACTIVE");
        long memberId = fixtures.insertMember("phone-changer");
        String before = phoneNumberOf(memberId);

        assertThatThrownBy(() -> memberPersonalInfoUpdateUseCase.updatePersonalInfo(updateCommand(memberId, PHONE_NUMBER)))
            .isInstanceOf(ApplicationException.class)
            .extracting("errorCode")
            .isEqualTo(WebErrorCode.MEMBER_PHONE_ALREADY_REGISTERED);

        assertThat(phoneNumberOf(memberId)).isEqualTo(before);
    }

    @Test
    @DisplayName("P2 대조: 아무도 쓰지 않는 번호로 개인정보를 수정하면 저장된다")
    void updatingToUnusedPhoneNumberIsSaved() {
        insertMember("phone-owner", "ACTIVE");
        long memberId = fixtures.insertMember("phone-changer");

        memberPersonalInfoUpdateUseCase.updatePersonalInfo(updateCommand(memberId, OTHER_PHONE_NUMBER));

        assertThat(phoneNumberOf(memberId)).isEqualTo(OTHER_PHONE_NUMBER);
    }

    @Test
    @DisplayName("P3 같은 번호의 미커밋 회원 INSERT를 기다리던(LOCK WAIT 관측) 번호 변경은 그 트랜잭션이 커밋되면 MEMBER_PHONE_ALREADY_REGISTERED이고 내 번호는 그대로다")
    void updateWaitingOnCommittedInsertIsConflict() throws Exception {
        long memberId = fixtures.insertMember("phone-changer");
        String before = phoneNumberOf(memberId);

        Throwable thrown = callWhileSamePhoneInsertIsUncommitted(
            () -> catchThrowable(() -> memberPersonalInfoUpdateUseCase.updatePersonalInfo(updateCommand(memberId, PHONE_NUMBER))),
            true
        );

        assertThat(thrown)
            .isInstanceOf(ApplicationException.class)
            .extracting("errorCode")
            .isEqualTo(WebErrorCode.MEMBER_PHONE_ALREADY_REGISTERED);
        assertThat(phoneNumberOf(memberId)).isEqualTo(before);
        assertThat(activeMemberCount()).isEqualTo(1);
    }

    private <T> T callWhileSamePhoneInsertIsUncommitted(Callable<T> call, boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection uncommitted = openAppUserConnection();
        Future<T> pending = null;
        boolean finished = false;
        try {
            uncommitted.setAutoCommit(false);
            insertUncommittedMember(uncommitted);

            pending = executor.submit(call);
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
            {"username":"%s","password":"Passw0rd!","nickname":"%s","fullName":"번호시험","gender":"MALE",
            "birthDate":19900101,"phoneNumber":"%s","pushNotificationEnabled":false,"marketingInfoEnabled":false,
            "eventInfoEnabled":false,"smsVerifyToken":"%s","mailVerifyToken":"%s"}
            """.formatted(
            NEW_USERNAME, NEW_NICKNAME, PHONE_NUMBER,
            memberJwtTokenProvider.createSmsVerifyToken(PHONE_NUMBER),
            memberJwtTokenProvider.createMailVerifyToken(NEW_USERNAME)
        );
        return mockMvc.perform(post(SIGN_UP_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private static void assertPhoneConflict(MockHttpServletResponse response) throws Exception {
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"MEMBER_PHONE_ALREADY_REGISTERED\"");
    }

    private static MemberPersonalInfoUpdateCommand updateCommand(long memberId, String phoneNumber) {
        return new MemberPersonalInfoUpdateCommand(memberId, "번호시험", phoneNumber, 19900101, "MALE", false, false, false);
    }

    private void insertMember(String username, String status) {
        jdbc.update(INSERT_MEMBER_SQL, username, username, username, PHONE_NUMBER, status);
    }

    private static void insertUncommittedMember(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(INSERT_MEMBER_SQL)) {
            statement.setString(1, "phone-uncommitted");
            statement.setString(2, "phone-uncommitted");
            statement.setString(3, "phone-uncommitted");
            statement.setString(4, PHONE_NUMBER);
            statement.setString(5, "ACTIVE");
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
        return jdbc.queryForObject("SELECT COUNT(*) FROM MEMBER WHERE phone_number = ?", Integer.class, PHONE_NUMBER);
    }

    private int activeMemberCount() {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM MEMBER WHERE phone_number = ? AND member_status <> 'DELETED'", Integer.class, PHONE_NUMBER);
    }

    private String phoneNumberOf(long memberId) {
        return jdbc.queryForObject("SELECT phone_number FROM MEMBER WHERE id = ?", String.class, memberId);
    }
}
