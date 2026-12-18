package com.tastyhouse.application.auth.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.application.admin.port.out.AdminQueryPort;
import com.tastyhouse.application.auth.port.in.AdminCurrentRoleQueryUseCase;

@Service
@Transactional(readOnly = true)
class AdminCurrentRoleQueryService implements AdminCurrentRoleQueryUseCase {

    private final AdminQueryPort adminQueryPort;

    public AdminCurrentRoleQueryService(AdminQueryPort adminQueryPort) {
        this.adminQueryPort = adminQueryPort;
    }

    @Override
    public Optional<String> findActiveRole(Long adminId) {
        if (adminId == null) {
            return Optional.empty();
        }
        return adminQueryPort.findActiveRole(adminId);
    }
}
