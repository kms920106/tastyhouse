package com.tastyhouse.webapi.integration.support;

import java.util.List;

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tastyhouse.application.auth.security.MemberUserDetails;
import com.tastyhouse.application.auth.token.MemberJwtTokenProvider;

public final class AccessTokenIssuer {

    private static final String MEMBER_ROLE = "ROLE_USER";

    private final MemberJwtTokenProvider memberJwtTokenProvider;

    AccessTokenIssuer(MemberJwtTokenProvider memberJwtTokenProvider) {
        this.memberJwtTokenProvider = memberJwtTokenProvider;
    }

    public String member(long memberId) {
        return issue(memberId, MEMBER_ROLE);
    }

    public String issue(long memberId, String role) {
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        MemberUserDetails principal = new MemberUserDetails(memberId, "member-" + memberId, authorities);
        UsernamePasswordAuthenticationToken authentication =
            new UsernamePasswordAuthenticationToken(principal, null, authorities);
        return memberJwtTokenProvider.createAccessToken(authentication);
    }

    public String bearer(String token) {
        return "Bearer " + token;
    }
}
