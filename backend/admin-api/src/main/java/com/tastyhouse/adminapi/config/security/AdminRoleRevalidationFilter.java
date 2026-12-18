package com.tastyhouse.adminapi.config.security;

import java.io.IOException;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.tastyhouse.application.auth.port.in.AdminCurrentRoleQueryUseCase;
import com.tastyhouse.security.jwt.JwtPrincipal;

class AdminRoleRevalidationFilter extends OncePerRequestFilter {

    private static final String ROLE_PREFIX = "ROLE_";
    private static final Set<String> ADMIN_ROLE_AUTHORITIES = Set.of("ROLE_ADMIN", "ROLE_SUPER_ADMIN");

    private final AdminCurrentRoleQueryUseCase adminCurrentRoleQueryUseCase;

    AdminRoleRevalidationFilter(AdminCurrentRoleQueryUseCase adminCurrentRoleQueryUseCase) {
        this.adminCurrentRoleQueryUseCase = adminCurrentRoleQueryUseCase;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
        throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null
            && authentication.getPrincipal() instanceof JwtPrincipal principal
            && isStale(principal, authentication)) {
            SecurityContextHolder.clearContext();
        }
        filterChain.doFilter(request, response);
    }

    private boolean isStale(JwtPrincipal principal, Authentication authentication) {
        Optional<String> activeRole = adminCurrentRoleQueryUseCase.findActiveRole(principal.getPrincipalId());
        if (activeRole.isEmpty()) {
            return true;
        }
        Set<String> claimedAdminRoles = authentication.getAuthorities().stream()
            .map(GrantedAuthority::getAuthority)
            .filter(ADMIN_ROLE_AUTHORITIES::contains)
            .collect(Collectors.toSet());
        return !claimedAdminRoles.isEmpty() && !claimedAdminRoles.equals(Set.of(ROLE_PREFIX + activeRole.get()));
    }
}
