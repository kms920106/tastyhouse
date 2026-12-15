package com.tastyhouse.application.auth.token;

import java.util.List;

import io.jsonwebtoken.JwtException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.application.auth.port.out.MemberJwtResult;
import com.tastyhouse.application.auth.security.MemberUserDetails;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.security.jwt.TokenType;
import com.tastyhouse.security.token.BlacklistRepository;
import com.tastyhouse.security.token.RefreshTokenRepository;

@Service
public class MemberTokenService {

    private final MemberJwtTokenProvider jwtTokenProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final BlacklistRepository blacklistRepository;
    private final MemberLoadPort memberLoadPort;

    public MemberTokenService(
        MemberJwtTokenProvider jwtTokenProvider,
        RefreshTokenRepository refreshTokenRepository,
        BlacklistRepository blacklistRepository,
        MemberLoadPort memberLoadPort
    ) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.refreshTokenRepository = refreshTokenRepository;
        this.blacklistRepository = blacklistRepository;
        this.memberLoadPort = memberLoadPort;
    }

    public MemberJwtResult issue(Member member, boolean rememberMe) {
        member.validateLoginAllowed();
        MemberUserDetails userDetails = new MemberUserDetails(
            member.getId(),
            member.getUsername(),
            List.of(new SimpleGrantedAuthority("ROLE_USER"))
        );
        return createTokens(new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities()), rememberMe);
    }

    public MemberJwtResult issue(Authentication authentication, boolean rememberMe) {
        if (!(authentication.getPrincipal() instanceof MemberUserDetails userDetails)
                || userDetails.getMemberId() == null) {
            throw new ResourceNotFoundException(ApplicationErrorCode.MEMBER_NOT_FOUND);
        }
        Member member = memberLoadPort.findById(MemberId.of(userDetails.getMemberId()))
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.MEMBER_NOT_FOUND));
        member.validateLoginAllowed();
        return createTokens(authentication, rememberMe);
    }

    private MemberJwtResult createTokens(Authentication authentication, boolean rememberMe) {
        String accessToken = jwtTokenProvider.createAccessToken(authentication);
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication, rememberMe);

        refreshTokenRepository.save(
                authentication.getName(),
                refreshToken,
                jwtTokenProvider.getRefreshTokenTtl(rememberMe)
        );

        return MemberJwtResult.of(
            accessToken,
            refreshToken,
            "Bearer"
        );
    }

    public MemberJwtResult refresh(String refreshToken) {
        if (!jwtTokenProvider.validateToken(refreshToken)) {
            throw new ApplicationException(WebErrorCode.AUTH_REFRESH_TOKEN_INVALID);
        }

        try {
            jwtTokenProvider.validateTokenType(refreshToken, TokenType.REFRESH);
        } catch (JwtException e) {
            throw new ApplicationException(WebErrorCode.AUTH_REFRESH_TOKEN_INVALID);
        }

        String username = jwtTokenProvider.getUsernameFromJWT(refreshToken);

        if (refreshTokenRepository.isInvalid(username, refreshToken)) {
            throw new ApplicationException(WebErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
        }

        Authentication authentication = jwtTokenProvider.getAuthentication(refreshToken);

        if (isLoginDenied(authentication)) {
            refreshTokenRepository.delete(username);
            throw new ApplicationException(WebErrorCode.AUTH_REFRESH_TOKEN_EXPIRED);
        }

        String newAccessToken = jwtTokenProvider.createAccessToken(authentication);
        String newRefreshToken = jwtTokenProvider.createRefreshToken(authentication);

        refreshTokenRepository.save(username, newRefreshToken, jwtTokenProvider.getRefreshTokenTtl(false));

        return MemberJwtResult.of(
            newAccessToken,
            newRefreshToken,
            "Bearer"
        );
    }

    public void revoke(String bearerToken) {
        String accessToken = extractToken(bearerToken);

        if (jwtTokenProvider.validateToken(accessToken)) {
            blacklistRepository.add(accessToken, jwtTokenProvider.getExpirationMillis(accessToken));
            refreshTokenRepository.delete(jwtTokenProvider.getUsernameFromJWT(accessToken));
        }
    }

    public void invalidateSession(String bearerToken) {
        if (!StringUtils.hasText(bearerToken) || !bearerToken.startsWith("Bearer ")) {
            return;
        }
        String accessToken = bearerToken.substring(7).trim();

        if (jwtTokenProvider.validateToken(accessToken)) {
            blacklistRepository.add(accessToken, jwtTokenProvider.getExpirationMillis(accessToken));
            refreshTokenRepository.delete(jwtTokenProvider.getUsernameFromJWT(accessToken));
        }
    }

    private boolean isLoginDenied(Authentication authentication) {
        if (!(authentication.getPrincipal() instanceof MemberUserDetails userDetails)
                || userDetails.getMemberId() == null) {
            return true;
        }
        return memberLoadPort.findById(MemberId.of(userDetails.getMemberId()))
                .map(member -> !member.isLoginAllowed())
                .orElse(true);
    }

    private String extractToken(String bearerToken) {
        if (!StringUtils.hasText(bearerToken) || !bearerToken.startsWith("Bearer ")) {
            throw new ApplicationException(WebErrorCode.AUTH_TOKEN_INVALID);
        }
        return bearerToken.substring(7).trim();
    }
}
