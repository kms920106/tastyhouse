package com.tastyhouse.ceoapi.integration.support;

import java.nio.charset.StandardCharsets;
import java.util.List;

import io.jsonwebtoken.io.Encoders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tastyhouse.application.auth.security.CeoUserDetails;
import com.tastyhouse.application.auth.token.CeoJwtTokenProvider;
import com.tastyhouse.security.jwt.JwtProperties;
import com.tastyhouse.security.jwt.JwtTokenProvider;

public final class AccessTokenIssuer {

    private static final String CEO_ROLE = "ROLE_CEO";
    private static final String MEMBER_ROLE = "ROLE_USER";
    private static final String MEMBER_ID_CLAIM = "memberId";
    private static final String FOREIGN_SECRET = Encoders.BASE64.encode(
        "integration-test-only-foreign-app-secret-not-ceo-key".getBytes(StandardCharsets.UTF_8));
    private static final long FOREIGN_TOKEN_TTL_MILLIS = 3_600_000L;

    private final CeoJwtTokenProvider ceoJwtTokenProvider;

    AccessTokenIssuer(CeoJwtTokenProvider ceoJwtTokenProvider) {
        this.ceoJwtTokenProvider = ceoJwtTokenProvider;
    }

    public String ceo(long ceoId) {
        return issue(ceoId, CEO_ROLE);
    }

    public String issue(long ceoId, String role) {
        return ceoJwtTokenProvider.createAccessToken(authentication(ceoId, "ceo-" + ceoId, role));
    }

    public String memberSignedWithForeignKey(long memberId) {
        JwtProperties foreignProperties = new JwtProperties(
            FOREIGN_SECRET, FOREIGN_TOKEN_TTL_MILLIS, FOREIGN_TOKEN_TTL_MILLIS, FOREIGN_TOKEN_TTL_MILLIS);
        JwtTokenProvider foreignProvider = new JwtTokenProvider(foreignProperties, MEMBER_ID_CLAIM, CeoUserDetails::new);
        return foreignProvider.createAccessToken(authentication(memberId, "member-" + memberId, MEMBER_ROLE));
    }

    public String bearer(String token) {
        return "Bearer " + token;
    }

    private Authentication authentication(long principalId, String username, String role) {
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        CeoUserDetails principal = new CeoUserDetails(principalId, username, authorities);
        return new UsernamePasswordAuthenticationToken(principal, null, authorities);
    }
}
