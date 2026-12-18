package com.tastyhouse.application.admin.port.out;

import java.util.Optional;

public interface AdminQueryPort {

    boolean existsByUsername(String username);

    Optional<String> findActiveRole(Long adminId);
}
