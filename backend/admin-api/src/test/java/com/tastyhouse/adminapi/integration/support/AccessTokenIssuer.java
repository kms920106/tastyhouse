package com.tastyhouse.adminapi.integration.support;

import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tastyhouse.application.auth.security.AdminUserDetails;
import com.tastyhouse.application.auth.token.AdminJwtTokenProvider;

public final class AccessTokenIssuer {

    private static final String ADMIN_ROLE = "ROLE_ADMIN";

    private final AdminJwtTokenProvider adminJwtTokenProvider;

    AccessTokenIssuer(AdminJwtTokenProvider adminJwtTokenProvider) {
        this.adminJwtTokenProvider = adminJwtTokenProvider;
    }

    public String admin(long adminId) {
        return issue(adminId, ADMIN_ROLE);
    }

    public String issue(long adminId, String role) {
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        AdminUserDetails principal = new AdminUserDetails(adminId, "admin-" + adminId, authorities);
        UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken(principal, null, authorities);
        return adminJwtTokenProvider.createAccessToken(authentication);
    }

    public String bearer(String token) {
        return "Bearer " + token;
    }
}
