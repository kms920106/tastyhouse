package com.tastyhouse.adminapi.integration.support;

import org.springframework.jdbc.core.JdbcTemplate;

public final class IntegrationFixtures {

    private final JdbcTemplate jdbc;

    private final String seedUsername;

    IntegrationFixtures(JdbcTemplate jdbc, String seedUsername) {
        this.jdbc = jdbc;
        this.seedUsername = seedUsername;
    }

    void cleanUp() {
        jdbc.update("DELETE FROM ADMIN WHERE username <> ?", seedUsername);
    }

    public long seedAccountId() {
        return jdbc.queryForObject("SELECT id FROM ADMIN WHERE username = ?", Long.class, seedUsername);
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }
}
