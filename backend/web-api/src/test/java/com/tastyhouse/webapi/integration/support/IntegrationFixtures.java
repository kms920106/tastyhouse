package com.tastyhouse.webapi.integration.support;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;

public final class IntegrationFixtures {

    private static final List<String> CLEANUP_TABLES = List.of(
        "MEMBER"
    );

    private final JdbcTemplate jdbc;

    IntegrationFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void cleanUp() {
        for (String table : CLEANUP_TABLES) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }
}
