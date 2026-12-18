package com.tastyhouse.adminapi.integration.support;

import java.nio.charset.StandardCharsets;
import java.util.List;

import io.jsonwebtoken.io.Encoders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tastyhouse.application.auth.security.AdminUserDetails;
import com.tastyhouse.application.auth.token.AdminJwtTokenProvider;
import com.tastyhouse.security.jwt.JwtProperties;
import com.tastyhouse.security.jwt.JwtTokenProvider;

public final class AccessTokenIssuer {

    private static final String ADMIN_ROLE = "ROLE_ADMIN";
    private static final String SUPER_ADMIN_ROLE = "ROLE_SUPER_ADMIN";
    private static final String ADMIN_ID_CLAIM = "adminId";
    private static final String FOREIGN_SECRET = Encoders.BASE64.encode(
        "integration-test-only-foreign-app-secret-not-admin-key".getBytes(StandardCharsets.UTF_8));
    private static final long FOREIGN_TOKEN_TTL_MILLIS = 3_600_000L;

    private final AdminJwtTokenProvider adminJwtTokenProvider;

    AccessTokenIssuer(AdminJwtTokenProvider adminJwtTokenProvider) {
        this.adminJwtTokenProvider = adminJwtTokenProvider;
    }

    public String admin(long adminId) {
        return issue(adminId, ADMIN_ROLE);
    }

    public String superAdmin(long adminId) {
        return issue(adminId, SUPER_ADMIN_ROLE);
    }

    public String issue(long adminId, String role) {
        return adminJwtTokenProvider.createAccessToken(authentication(adminId, role));
    }

    public String refresh(long adminId) {
        return adminJwtTokenProvider.createRefreshToken(authentication(adminId, ADMIN_ROLE));
    }

    public String signedWithForeignKey(long principalId, String role) {
        JwtProperties foreignProperties = new JwtProperties(
            FOREIGN_SECRET, FOREIGN_TOKEN_TTL_MILLIS, FOREIGN_TOKEN_TTL_MILLIS, FOREIGN_TOKEN_TTL_MILLIS);
        JwtTokenProvider foreignProvider = new JwtTokenProvider(foreignProperties, ADMIN_ID_CLAIM, AdminUserDetails::new);
        return foreignProvider.createAccessToken(authentication(principalId, role));
    }

    public String bearer(String token) {
        return "Bearer " + token;
    }

    private Authentication authentication(long principalId, String role) {
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        AdminUserDetails principal = new AdminUserDetails(principalId, "admin-" + principalId, authorities);
        return new UsernamePasswordAuthenticationToken(principal, null, authorities);
    }
}
