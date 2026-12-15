package com.tastyhouse.ceoapi.integration.support;

import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tastyhouse.application.auth.security.CeoUserDetails;
import com.tastyhouse.application.auth.token.CeoJwtTokenProvider;

public final class AccessTokenIssuer {

    private static final String CEO_ROLE = "ROLE_CEO";

    private final CeoJwtTokenProvider ceoJwtTokenProvider;

    AccessTokenIssuer(CeoJwtTokenProvider ceoJwtTokenProvider) {
        this.ceoJwtTokenProvider = ceoJwtTokenProvider;
    }

    public String ceo(long ceoId) {
        return issue(ceoId, CEO_ROLE);
    }

    public String issue(long ceoId, String role) {
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        CeoUserDetails principal = new CeoUserDetails(ceoId, "ceo-" + ceoId, authorities);
        UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken(principal, null, authorities);
        return ceoJwtTokenProvider.createAccessToken(authentication);
    }

    public String bearer(String token) {
        return "Bearer " + token;
    }
}
