package com.tastyhouse.application.auth.port.in;

import java.util.Optional;

public interface AdminCurrentRoleQueryUseCase {

    Optional<String> findActiveRole(Long adminId);
}
