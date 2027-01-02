package com.tastyhouse.webapi.integration.auth;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.application.auth.port.out.SocialOAuthResult;
import com.tastyhouse.application.auth.port.out.SocialProfile;
import com.tastyhouse.application.auth.token.MemberJwtTokenProvider;
import com.tastyhouse.security.token.SocialTempTokenProvider;
import com.tastyhouse.security.token.SocialTempTokenRepository;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.willReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class SocialSignUpIntegrationTest extends IntegrationTestSupport {

    private static final String SOCIAL_SIGN_UP_PATH = "/api/auth/v1/signup/social";
    private static final String USERNAME = "social-new@example.com";
    private static final String NICKNAME = "소셜신규회원";
    private static final String PHONE_NUMBER = "01900000001";
    private static final String CREDENTIAL = "kakao-access-token";
    private static final String PROVIDER_ID = "kakao-provider-id";

    @Autowired
    private MemberJwtTokenProvider memberJwtTokenProvider;

    @Autowired
    private SocialTempTokenRepository socialTempTokenRepository;

    private String tempToken;

    @BeforeEach
    void givenKakaoUserWithTempToken() {
        tempToken = UUID.randomUUID().toString();
        socialTempTokenRepository.save(SocialTempTokenProvider.KAKAO, tempToken, CREDENTIAL);
        SocialProfile profile = new SocialProfile(
            PROVIDER_ID, USERNAME, "카카오닉네임", null, null, null, null, null, null, null);
        willReturn(SocialOAuthResult.success(profile)).given(kakaoOAuthClient).fetchProfile(any());
    }

    @Test
    @DisplayName("G1 두 인증 토큰이 입력한 번호·이메일과 같으면 201이고 회원과 소셜 연결이 1건씩 생기며 임시 토큰은 지워진다")
    void signUpWithVerifiedOwnerIsCreated() throws Exception {
        MockHttpServletResponse response = signUp(smsToken(PHONE_NUMBER), mailToken(USERNAME));

        assertThat(response.getStatus()).isEqualTo(201);
        assertThat(memberCount()).isEqualTo(1);
        assertThat(socialAccountCount()).isEqualTo(1);
        assertThat(savedCredential()).isNull();
    }

    @Test
    @DisplayName("G2 다른 번호로 받은 휴대폰 토큰이면 400 MEMBER_PHONE_MISMATCH이고 아무것도 저장하지 않으며 임시 토큰은 남는다")
    void signUpWithTokenOfDifferentPhoneNumberIsRejected() throws Exception {
        MockHttpServletResponse response = signUp(smsToken("01900000002"), mailToken(USERNAME));

        assertRejected(response, 400, "MEMBER_PHONE_MISMATCH");
        assertNothingSaved();
    }

    @Test
    @DisplayName("G3 다른 이메일로 받은 이메일 토큰이면 400 MEMBER_EMAIL_MISMATCH이고 아무것도 저장하지 않는다")
    void signUpWithTokenOfDifferentEmailIsRejected() throws Exception {
        MockHttpServletResponse response = signUp(smsToken(PHONE_NUMBER), mailToken("other@example.com"));

        assertRejected(response, 400, "MEMBER_EMAIL_MISMATCH");
        assertNothingSaved();
    }

    @Test
    @DisplayName("G4 휴대폰 토큰이 없으면 400 MEMBER_SIGNUP_PHONE_REQUIRED이고 아무것도 저장하지 않는다")
    void signUpWithoutSmsTokenIsRejected() throws Exception {
        MockHttpServletResponse response = signUp(null, mailToken(USERNAME));

        assertRejected(response, 400, "MEMBER_SIGNUP_PHONE_REQUIRED");
        assertNothingSaved();
    }

    @Test
    @DisplayName("G5 기존 회원과 같은 아이디면 409 MEMBER_USERNAME_DUPLICATED이고 소셜 연결을 만들지 않는다")
    void signUpWithExistingUsernameIsConflict() throws Exception {
        fixtures.insertMember(USERNAME);

        assertRejected(signUp(smsToken(PHONE_NUMBER), mailToken(USERNAME)), 409, "MEMBER_USERNAME_DUPLICATED");
        assertThat(memberCount()).isEqualTo(1);
        assertThat(socialAccountCount()).isZero();
    }

    @Test
    @DisplayName("G6 기존 회원과 같은 닉네임이면 409 MEMBER_NICKNAME_DUPLICATED이고 소셜 연결을 만들지 않는다")
    void signUpWithExistingNicknameIsConflict() throws Exception {
        fixtures.insertMember(NICKNAME);

        assertRejected(signUp(smsToken(PHONE_NUMBER), mailToken(USERNAME)), 409, "MEMBER_NICKNAME_DUPLICATED");
        assertThat(memberCount()).isEqualTo(1);
        assertThat(socialAccountCount()).isZero();
    }

    private MockHttpServletResponse signUp(String smsToken, String mailToken) throws Exception {
        String smsTokenField = smsToken == null ? "" : "\"smsVerifyToken\":\"%s\",".formatted(smsToken);
        String body = """
            {"provider":"KAKAO","tempToken":"%s","username":"%s","nickname":"%s","fullName":"소셜시험","gender":"MALE",
            "birthDate":19900101,"phoneNumber":"%s","pushNotificationEnabled":false,"marketingInfoEnabled":false,
            "eventInfoEnabled":false,%s"mailVerifyToken":"%s"}
            """.formatted(tempToken, USERNAME, NICKNAME, PHONE_NUMBER, smsTokenField, mailToken);
        return mockMvc.perform(post(SOCIAL_SIGN_UP_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private String smsToken(String phoneNumber) {
        return memberJwtTokenProvider.createSmsVerifyToken(phoneNumber);
    }

    private String mailToken(String email) {
        return memberJwtTokenProvider.createMailVerifyToken(email);
    }

    private static void assertRejected(MockHttpServletResponse response, int status, String errorCode) throws Exception {
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"" + errorCode + "\"");
        assertThat(response.getStatus()).isEqualTo(status);
    }

    private void assertNothingSaved() {
        assertThat(memberCount()).isZero();
        assertThat(socialAccountCount()).isZero();
        assertThat(savedCredential()).isEqualTo(CREDENTIAL);
    }

    private String savedCredential() {
        return socialTempTokenRepository.findCredential(SocialTempTokenProvider.KAKAO, tempToken);
    }

    private int memberCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM MEMBER", Integer.class);
    }

    private int socialAccountCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM MEMBER_SOCIAL_ACCOUNT", Integer.class);
    }
}
