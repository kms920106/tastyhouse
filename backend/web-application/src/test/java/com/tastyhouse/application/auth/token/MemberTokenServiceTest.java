package com.tastyhouse.application.auth.token;

import java.util.Base64;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.auth.port.out.MemberJwtResult;
import com.tastyhouse.application.auth.security.MemberUserDetails;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.security.jwt.JwtProperties;
import com.tastyhouse.security.token.BlacklistRepository;
import com.tastyhouse.security.token.RefreshTokenRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class MemberTokenServiceTest {

    private static final Long MEMBER_ID = 7L;
    private static final String USERNAME = "tasty";

    private MemberJwtTokenProvider jwtTokenProvider;
    private RefreshTokenRepository refreshTokenRepository;
    private BlacklistRepository blacklistRepository;
    private MemberLoadPort memberLoadPort;
    private MemberTokenService service;

    @BeforeEach
    void setUp() {
        String secret = Base64.getEncoder().encodeToString("member-token-service-test-secret-key-0123456789".getBytes());
        JwtProperties properties = new JwtProperties(secret, 3_600_000L, 604_800_000L, 2_592_000_000L);
        jwtTokenProvider = new MemberJwtTokenProvider(properties);
        refreshTokenRepository = mock(RefreshTokenRepository.class);
        blacklistRepository = mock(BlacklistRepository.class);
        memberLoadPort = mock(MemberLoadPort.class);
        service = new MemberTokenService(jwtTokenProvider, refreshTokenRepository, blacklistRepository, memberLoadPort);
    }

    @Test
    @DisplayName("ACTIVE 회원의 refresh token이면 새 토큰 한 쌍을 발급하고 저장한다")
    void refreshActiveMember() {
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication(MEMBER_ID));
        storedRefreshTokenIs(refreshToken);
        memberStatusIs(MemberStatus.ACTIVE);

        MemberJwtResult result = service.refresh(refreshToken);

        assertThat(result.accessToken()).isNotBlank();
        assertThat(result.refreshToken()).isNotBlank();
        verify(refreshTokenRepository).save(eq(USERNAME), eq(result.refreshToken()), anyLong());
    }

    @Test
    @DisplayName("access token을 refresh 자리에 보내면 AUTH_REFRESH_TOKEN_INVALID로 거부한다")
    void refreshRejectsAccessToken() {
        String accessToken = jwtTokenProvider.createAccessToken(authentication(MEMBER_ID));

        assertThatThrownBy(() -> service.refresh(accessToken))
            .isInstanceOf(ApplicationException.class)
            .hasFieldOrPropertyWithValue("errorCode", WebErrorCode.AUTH_REFRESH_TOKEN_INVALID);
        verify(refreshTokenRepository, never()).save(anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("저장된 refresh token과 다르면 AUTH_REFRESH_TOKEN_EXPIRED로 거부한다")
    void refreshRejectsMismatchedToken() {
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication(MEMBER_ID));
        when(refreshTokenRepository.isInvalid(USERNAME, refreshToken)).thenReturn(true);

        assertThatThrownBy(() -> service.refresh(refreshToken))
            .isInstanceOf(ApplicationException.class)
            .hasFieldOrPropertyWithValue("errorCode", WebErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
        verify(refreshTokenRepository, never()).save(anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("탈퇴(DELETED) 회원의 refresh token이면 저장값을 지우고 AUTH_REFRESH_TOKEN_EXPIRED로 거부한다")
    void refreshRejectsWithdrawnMember() {
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication(MEMBER_ID));
        storedRefreshTokenIs(refreshToken);
        memberStatusIs(MemberStatus.DELETED);

        assertThatThrownBy(() -> service.refresh(refreshToken))
            .isInstanceOf(ApplicationException.class)
            .hasFieldOrPropertyWithValue("errorCode", WebErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
        verify(refreshTokenRepository).delete(USERNAME);
        verify(refreshTokenRepository, never()).save(anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("회원 행이 없으면 저장값을 지우고 AUTH_REFRESH_TOKEN_EXPIRED로 거부한다")
    void refreshRejectsMissingMember() {
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication(MEMBER_ID));
        storedRefreshTokenIs(refreshToken);
        when(memberLoadPort.findById(MemberId.of(MEMBER_ID))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.refresh(refreshToken))
            .isInstanceOf(ApplicationException.class)
            .hasFieldOrPropertyWithValue("errorCode", WebErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
        verify(refreshTokenRepository).delete(USERNAME);
        verify(refreshTokenRepository, never()).save(anyString(), anyString(), anyLong());
    }

    @Test
    @DisplayName("memberId 클레임이 없으면 저장값을 지우고 AUTH_REFRESH_TOKEN_EXPIRED로 거부한다")
    void refreshRejectsTokenWithoutMemberId() {
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication(null));
        storedRefreshTokenIs(refreshToken);

        assertThatThrownBy(() -> service.refresh(refreshToken))
            .isInstanceOf(ApplicationException.class)
            .hasFieldOrPropertyWithValue("errorCode", WebErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
        verify(refreshTokenRepository).delete(USERNAME);
        verifyNoInteractions(memberLoadPort);
    }

    @Test
    @DisplayName("정지(SUSPENDED) 회원은 지금과 같이 갱신에 성공한다")
    void refreshAllowsSuspendedMember() {
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication(MEMBER_ID));
        storedRefreshTokenIs(refreshToken);
        memberStatusIs(MemberStatus.SUSPENDED);

        MemberJwtResult result = service.refresh(refreshToken);

        assertThat(result.refreshToken()).isNotBlank();
        verify(refreshTokenRepository, never()).delete(anyString());
    }

    @Test
    @DisplayName("invalidateSession은 유효한 Bearer 토큰을 블랙리스트에 넣고 refresh token을 지운다")
    void invalidateSessionBlacklistsAndDeletesRefreshToken() {
        String accessToken = jwtTokenProvider.createAccessToken(authentication(MEMBER_ID));

        service.invalidateSession("Bearer " + accessToken);

        verify(blacklistRepository).add(eq(accessToken), anyLong());
        verify(refreshTokenRepository).delete(USERNAME);
    }

    @Test
    @DisplayName("invalidateSession은 값이 없거나 Bearer 형식이 아니면 아무것도 하지 않는다")
    void invalidateSessionIgnoresMalformedHeader() {
        String accessToken = jwtTokenProvider.createAccessToken(authentication(MEMBER_ID));

        service.invalidateSession(null);
        service.invalidateSession(accessToken);

        verifyNoInteractions(blacklistRepository, refreshTokenRepository);
    }

    private Authentication authentication(Long memberId) {
        MemberUserDetails userDetails = new MemberUserDetails(memberId, USERNAME, List.of(new SimpleGrantedAuthority("ROLE_USER")));
        return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    }

    private void storedRefreshTokenIs(String refreshToken) {
        when(refreshTokenRepository.isInvalid(USERNAME, refreshToken)).thenReturn(false);
    }

    private void memberStatusIs(MemberStatus status) {
        when(memberLoadPort.findById(MemberId.of(MEMBER_ID))).thenReturn(Optional.of(member(status)));
    }

    private static Member member(MemberStatus status) {
        return Member.reconstitute(
            MEMBER_ID, USERNAME, "encoded", "nick", "name", null, null, null,
            null, null, null, false, false, false, status, null, null
        );
    }
}
