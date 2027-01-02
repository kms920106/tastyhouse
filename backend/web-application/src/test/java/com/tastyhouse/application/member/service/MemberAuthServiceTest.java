package com.tastyhouse.application.member.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.tastyhouse.application.auth.token.MemberJwtTokenProvider;
import com.tastyhouse.application.auth.token.MemberTokenService;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.WebErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemberAuthServiceTest {

    private static final String PHONE_NUMBER = "01012345678";
    private static final String USERNAME = "user@tastyhouse.com";
    private static final String SMS_TOKEN = "sms-token";
    private static final String MAIL_TOKEN = "mail-token";

    private MemberJwtTokenProvider jwtTokenProvider;
    private MemberAuthService service;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = mock(MemberJwtTokenProvider.class);
        when(jwtTokenProvider.isInvalidSmsVerifyToken(SMS_TOKEN)).thenReturn(false);
        when(jwtTokenProvider.getPhoneNumberFromSmsVerifyToken(SMS_TOKEN)).thenReturn(PHONE_NUMBER);
        when(jwtTokenProvider.validateMailVerifyToken(MAIL_TOKEN)).thenReturn(true);
        when(jwtTokenProvider.getEmailFromMailVerifyToken(MAIL_TOKEN)).thenReturn(USERNAME);
        service = new MemberAuthService(
            mock(MemberLoadPort.class), mock(PasswordEncoder.class), jwtTokenProvider, mock(MemberTokenService.class)
        );
    }

    @Test
    @DisplayName("verifySignUpTokens: 두 토큰이 유효하고 번호·이메일이 입력값과 같으면 통과한다")
    void acceptsVerifiedOwner() {
        assertThatCode(() -> service.verifySignUpTokens(PHONE_NUMBER, SMS_TOKEN, USERNAME, MAIL_TOKEN))
            .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("verifySignUpTokens: 휴대폰 토큰이 없으면 MEMBER_SIGNUP_PHONE_REQUIRED다")
    void rejectsMissingSmsToken(String smsToken) {
        assertRejected(PHONE_NUMBER, smsToken, USERNAME, MAIL_TOKEN, WebErrorCode.MEMBER_SIGNUP_PHONE_REQUIRED);
    }

    @Test
    @DisplayName("verifySignUpTokens: 휴대폰 토큰이 무효·만료면 MEMBER_SIGNUP_PHONE_REQUIRED다")
    void rejectsExpiredSmsToken() {
        when(jwtTokenProvider.isInvalidSmsVerifyToken(SMS_TOKEN)).thenReturn(true);

        assertRejected(PHONE_NUMBER, SMS_TOKEN, USERNAME, MAIL_TOKEN, WebErrorCode.MEMBER_SIGNUP_PHONE_REQUIRED);
    }

    @Test
    @DisplayName("verifySignUpTokens: 인증한 번호와 입력한 번호가 다르면 MEMBER_PHONE_MISMATCH다")
    void rejectsDifferentPhoneNumber() {
        assertRejected("01099999999", SMS_TOKEN, USERNAME, MAIL_TOKEN, WebErrorCode.MEMBER_PHONE_MISMATCH);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @NullSource
    @ValueSource(strings = {"", " "})
    @DisplayName("verifySignUpTokens: 이메일 토큰이 없으면 MEMBER_SIGNUP_EMAIL_REQUIRED다")
    void rejectsMissingMailToken(String mailToken) {
        assertRejected(PHONE_NUMBER, SMS_TOKEN, USERNAME, mailToken, WebErrorCode.MEMBER_SIGNUP_EMAIL_REQUIRED);
    }

    @Test
    @DisplayName("verifySignUpTokens: 이메일 토큰이 무효·만료면 MEMBER_EMAIL_AUTH_EXPIRED다")
    void rejectsExpiredMailToken() {
        when(jwtTokenProvider.validateMailVerifyToken(MAIL_TOKEN)).thenReturn(false);

        assertRejected(PHONE_NUMBER, SMS_TOKEN, USERNAME, MAIL_TOKEN, WebErrorCode.MEMBER_EMAIL_AUTH_EXPIRED);
    }

    @Test
    @DisplayName("verifySignUpTokens: 인증한 이메일과 입력한 아이디가 다르면 MEMBER_EMAIL_MISMATCH다")
    void rejectsDifferentEmail() {
        assertRejected(PHONE_NUMBER, SMS_TOKEN, "other@tastyhouse.com", MAIL_TOKEN, WebErrorCode.MEMBER_EMAIL_MISMATCH);
    }

    private void assertRejected(
        String phoneNumber, String smsToken, String username, String mailToken, WebErrorCode expected
    ) {
        assertThatThrownBy(() -> service.verifySignUpTokens(phoneNumber, smsToken, username, mailToken))
            .isInstanceOfSatisfying(ApplicationException.class, e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
