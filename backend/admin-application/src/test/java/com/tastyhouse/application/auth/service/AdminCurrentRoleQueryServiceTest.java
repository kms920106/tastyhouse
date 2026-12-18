package com.tastyhouse.application.auth.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.application.admin.port.out.AdminQueryPort;

import static org.assertj.core.api.Assertions.assertThat;

class AdminCurrentRoleQueryServiceTest {

    private static final Long ACTIVE_ADMIN_ID = 1L;
    private static final Long INACTIVE_ADMIN_ID = 2L;
    private static final Long MISSING_ADMIN_ID = 3L;

    private FakeAdminQueryPort adminQueryPort;
    private AdminCurrentRoleQueryService adminCurrentRoleQueryService;

    @BeforeEach
    void setUp() {
        adminQueryPort = new FakeAdminQueryPort();
        adminQueryPort.activeRoles.put(ACTIVE_ADMIN_ID, "SUPER_ADMIN");
        adminCurrentRoleQueryService = new AdminCurrentRoleQueryService(adminQueryPort);
    }

    @Test
    @DisplayName("ACTIVE 관리자면 DB의 현재 역할 문자열을 돌려준다")
    void activeAdminReturnsCurrentRole() {
        assertThat(adminCurrentRoleQueryService.findActiveRole(ACTIVE_ADMIN_ID)).contains("SUPER_ADMIN");
    }

    @Test
    @DisplayName("INACTIVE이거나 행이 없으면 empty다")
    void inactiveOrMissingAdminReturnsEmpty() {
        assertThat(adminCurrentRoleQueryService.findActiveRole(INACTIVE_ADMIN_ID)).isEmpty();
        assertThat(adminCurrentRoleQueryService.findActiveRole(MISSING_ADMIN_ID)).isEmpty();
    }

    @Test
    @DisplayName("adminId가 null이면 포트를 호출하지 않고 empty다")
    void nullAdminIdSkipsPort() {
        assertThat(adminCurrentRoleQueryService.findActiveRole(null)).isEmpty();
        assertThat(adminQueryPort.findActiveRoleCalls).isZero();
    }

    private static final class FakeAdminQueryPort implements AdminQueryPort {

        private final Map<Long, String> activeRoles = new HashMap<>();
        private int findActiveRoleCalls;

        @Override
        public boolean existsByUsername(String username) {
            return false;
        }

        @Override
        public Optional<String> findActiveRole(Long adminId) {
            findActiveRoleCalls++;
            return Optional.ofNullable(activeRoles.get(adminId));
        }
    }
}
