package com.tastyhouse.webapi.integration.support;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

public final class IntegrationFixtures {

    private static final List<String> CLEANUP_TABLES = List.of(
        "TOSS_PAYMENT_RECORD",
        "PAYMENT",
        "ORDERS",
        "SHOP",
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

    public long insertMember(String username) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER (username, nickname, full_name, gender, phone_number, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            username, username, username, "MALE", "01012345678", now, now
        );
    }

    public long insertShop(String name) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP (station_id, name, latitude, longitude, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            1L, name, 37.5, 127.0, now, now
        );
    }

    public long insertPendingOrder(long memberId, long shopId, String orderNumber, int finalAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO ORDERS (member_id, shop_id, order_number, order_method, order_status, orderer_name, orderer_phone, "
                + "total_product_amount, final_amount, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, shopId, orderNumber, "TAKEOUT", "PENDING", "주문자", "01012345678",
            finalAmount, finalAmount, now, now
        );
    }

    public long insertPendingCardPayment(long orderId, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_order_id, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            orderId, "CREDIT_CARD", "PENDING", amount, pgOrderId, now, now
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
