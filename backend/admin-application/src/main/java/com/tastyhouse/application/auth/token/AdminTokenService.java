package com.tastyhouse.application.auth.token;

import java.util.Set;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.tastyhouse.domain.admin.model.Admin;
import com.tastyhouse.application.admin.port.out.write.AdminLoadPort;
import com.tastyhouse.application.auth.port.out.AdminJwtResult;
import com.tastyhouse.application.auth.security.AdminUserDetails;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.security.jwt.TokenType;
import com.tastyhouse.security.token.BlacklistRepository;
import com.tastyhouse.security.token.RefreshTokenRepository;

@Service
public class AdminTokenService {

    private final AdminJwtTokenProvider jwtTokenProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final BlacklistRepository blacklistRepository;
    private final AdminLoadPort adminLoadPort;

    public AdminTokenService(
        AdminJwtTokenProvider jwtTokenProvider,
        RefreshTokenRepository refreshTokenRepository,
        BlacklistRepository blacklistRepository,
        AdminLoadPort adminLoadPort
    ) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.refreshTokenRepository = refreshTokenRepository;
        this.blacklistRepository = blacklistRepository;
        this.adminLoadPort = adminLoadPort;
    }

    public AdminJwtResult issue(Authentication authentication, boolean rememberMe) {
        String accessToken = jwtTokenProvider.createAccessToken(authentication);
        String refreshToken = jwtTokenProvider.createRefreshToken(authentication, rememberMe);

        refreshTokenRepository.save(
                authentication.getName(),
                refreshToken,
                jwtTokenProvider.getRefreshTokenTtl(rememberMe)
        );

        return AdminJwtResult.of(accessToken, refreshToken, "Bearer");
    }

    @Transactional(readOnly = true)
    public AdminJwtResult refresh(String refreshToken) {
        if (!jwtTokenProvider.validateToken(refreshToken)) {
            throw new ApplicationException(AdminErrorCode.ADMIN_AUTHENTICATION_FAILED, "유효하지 않은 Refresh Token입니다.");
        }
        jwtTokenProvider.validateTokenType(refreshToken, TokenType.REFRESH);

        String username = jwtTokenProvider.getUsernameFromJWT(refreshToken);

        if (refreshTokenRepository.isInvalid(username, refreshToken)) {
            throw new ApplicationException(AdminErrorCode.ADMIN_AUTHENTICATION_FAILED, "만료되었거나 이미 로그아웃된 Refresh Token입니다.");
        }

        Admin admin = adminLoadPort.findByUsername(username)
            .orElseThrow(() -> new ApplicationException(AdminErrorCode.ADMIN_AUTHENTICATION_FAILED, "존재하지 않는 관리자입니다."));
        if (!admin.isActive()) {
            refreshTokenRepository.delete(username);
            throw new ApplicationException(AdminErrorCode.ADMIN_ACCOUNT_INACTIVE);
        }

        Set<GrantedAuthority> authorities = Set.of(new SimpleGrantedAuthority("ROLE_" + admin.getRole().name()));
        AdminUserDetails principal = new AdminUserDetails(admin, authorities);
        Authentication authentication = new UsernamePasswordAuthenticationToken(principal, null, authorities);
        String newAccessToken = jwtTokenProvider.createAccessToken(authentication);
        String newRefreshToken = jwtTokenProvider.createRefreshToken(authentication);

        refreshTokenRepository.save(username, newRefreshToken, jwtTokenProvider.getRefreshTokenTtl(false));

        return AdminJwtResult.of(newAccessToken, newRefreshToken, "Bearer");
    }

    public void revoke(String bearerToken) {
        String accessToken = extractToken(bearerToken);

        if (jwtTokenProvider.validateToken(accessToken)) {

            jwtTokenProvider.validateTokenType(accessToken, TokenType.ACCESS);
            blacklistRepository.add(accessToken, jwtTokenProvider.getExpirationMillis(accessToken));
            refreshTokenRepository.delete(jwtTokenProvider.getUsernameFromJWT(accessToken));
        }
    }

    private String extractToken(String bearerToken) {
        if (!StringUtils.hasText(bearerToken) || !bearerToken.startsWith("Bearer ")) {
            throw new ApplicationException(AdminErrorCode.ADMIN_AUTHENTICATION_FAILED, "유효하지 않은 토큰입니다.");
        }
        return bearerToken.substring(7).trim();
    }
}
