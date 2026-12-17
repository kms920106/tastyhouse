package com.tastyhouse.ceoapi.integration.support;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

public final class IntegrationFixtures {

    private static final List<String> CLEANUP_TABLES = List.of(
        "RESERVATION",
        "RESERVATION_SLOT",
        "SHOP",
        "MEMBER"
    );

    private final JdbcTemplate jdbc;

    private final String seedUsername;

    IntegrationFixtures(JdbcTemplate jdbc, String seedUsername) {
        this.jdbc = jdbc;
        this.seedUsername = seedUsername;
    }

    void cleanUp() {
        for (String table : CLEANUP_TABLES) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("DELETE FROM CEO WHERE username <> ?", seedUsername);
    }

    public long seedAccountId() {
        return jdbc.queryForObject("SELECT id FROM CEO WHERE username = ?", Long.class, seedUsername);
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public long insertCeo(String username) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO CEO (username, password, name, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            username, "integration-unused-password", username, now, now
        );
    }

    public long insertShop(long ceoId, String name) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP (ceo_id, station_id, name, latitude, longitude, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            ceoId, 1L, name, 37.5, 127.0, now, now
        );
    }

    public long insertMember(String username) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER (username, nickname, full_name, gender, phone_number, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            username, username, username, "MALE", "01012345678", now, now
        );
    }

    public long insertReservationSlot(long shopId, LocalDate date, LocalTime time, int capacity, int reservedCount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO RESERVATION_SLOT (shop_id, slot_date, slot_time, capacity, reserved_count, version, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            shopId, date, time, capacity, reservedCount, 0L, now, now
        );
    }

    public long insertPendingReservation(long memberId, long shopId, LocalDate date, LocalTime time) {
        return insertReservation(memberId, shopId, date, time, "PENDING");
    }

    public long insertReservation(long memberId, long shopId, LocalDate date, LocalTime time, String status) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO RESERVATION (member_id, shop_id, reservation_date, reservation_time, party_size, status, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, shopId, date, time, 2, status, now, now
        );
    }

    private long insert(String sql, Object... args) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, keyHolder);
        return Objects.requireNonNull(keyHolder.getKey()).longValue();
    }
}
