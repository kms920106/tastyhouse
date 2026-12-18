package com.tastyhouse.application.auth.token;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.jsonwebtoken.io.Encoders;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import com.tastyhouse.domain.admin.model.Admin;
import com.tastyhouse.domain.admin.model.AdminRole;
import com.tastyhouse.domain.admin.model.AdminStatus;
import com.tastyhouse.application.admin.port.out.write.AdminLoadPort;
import com.tastyhouse.application.auth.port.out.AdminJwtResult;
import com.tastyhouse.application.auth.security.AdminUserDetails;
import com.tastyhouse.security.jwt.JwtProperties;
import com.tastyhouse.security.token.BlacklistRepository;
import com.tastyhouse.security.token.RefreshTokenRepository;

import static org.assertj.core.api.Assertions.assertThat;

class AdminTokenServiceTest {

    private static final String SECRET = Encoders.BASE64.encode(
        "admin-token-service-unit-test-secret-key-0123456789".getBytes(StandardCharsets.UTF_8));
    private static final long TTL_MILLIS = 3_600_000L;
    private static final Long ADMIN_ID = 7L;
    private static final String USERNAME = "demoted-admin";

    private AdminJwtTokenProvider jwtTokenProvider;
    private InMemoryRefreshTokenRepository refreshTokenRepository;
    private AdminTokenService adminTokenService;

    @BeforeEach
    void setUp() {
        jwtTokenProvider = new AdminJwtTokenProvider(new JwtProperties(SECRET, TTL_MILLIS, TTL_MILLIS, TTL_MILLIS));
        refreshTokenRepository = new InMemoryRefreshTokenRepository();
        Admin demotedAdmin = Admin.reconstitute(ADMIN_ID, USERNAME, "encoded", "강등 관리자", AdminRole.ADMIN, AdminStatus.ACTIVE);
        adminTokenService = new AdminTokenService(
            jwtTokenProvider,
            refreshTokenRepository,
            new NoOpBlacklistRepository(),
            new SingleAdminLoadPort(demotedAdmin)
        );
    }

    @Test
    @DisplayName("refresh 토큰 claim이 ROLE_SUPER_ADMIN이어도 DB 역할이 ADMIN이면 새 토큰의 권한은 ROLE_ADMIN이다")
    void refreshIssuesAuthorityFromCurrentDbRole() {
        String staleRefreshToken = jwtTokenProvider.createRefreshToken(authentication("ROLE_SUPER_ADMIN"));
        refreshTokenRepository.save(USERNAME, staleRefreshToken, TTL_MILLIS);

        AdminJwtResult result = adminTokenService.refresh(staleRefreshToken);

        Authentication accessAuthentication = jwtTokenProvider.getAuthentication(result.accessToken());
        assertThat(accessAuthentication.getAuthorities())
            .extracting(GrantedAuthority::getAuthority)
            .containsExactly("ROLE_ADMIN");
        assertThat(((AdminUserDetails) accessAuthentication.getPrincipal()).getPrincipalId()).isEqualTo(ADMIN_ID);
        Authentication refreshAuthentication = jwtTokenProvider.getAuthentication(result.refreshToken());
        assertThat(refreshAuthentication.getAuthorities())
            .extracting(GrantedAuthority::getAuthority)
            .containsExactly("ROLE_ADMIN");
    }

    private Authentication authentication(String role) {
        List<GrantedAuthority> authorities = List.of(new SimpleGrantedAuthority(role));
        AdminUserDetails principal = new AdminUserDetails(ADMIN_ID, USERNAME, authorities);
        return new UsernamePasswordAuthenticationToken(principal, null, authorities);
    }

    private static final class InMemoryRefreshTokenRepository implements RefreshTokenRepository {

        private final Map<String, String> tokens = new HashMap<>();

        @Override
        public void save(String username, String refreshToken, long ttlMillis) {
            tokens.put(username, refreshToken);
        }

        @Override
        public String find(String username) {
            return tokens.get(username);
        }

        @Override
        public void delete(String username) {
            tokens.remove(username);
        }
    }

    private static final class NoOpBlacklistRepository implements BlacklistRepository {

        @Override
        public void add(String accessToken, long expirationMillis) {
        }

        @Override
        public boolean contains(String accessToken) {
            return false;
        }
    }

    private static final class SingleAdminLoadPort implements AdminLoadPort {

        private final Admin admin;

        private SingleAdminLoadPort(Admin admin) {
            this.admin = admin;
        }

        @Override
        public Optional<Admin> findByUsername(String username) {
            return admin.getUsername().equals(username) ? Optional.of(admin) : Optional.empty();
        }

        @Override
        public boolean existsByUsername(String username) {
            return admin.getUsername().equals(username);
        }
    }
}
