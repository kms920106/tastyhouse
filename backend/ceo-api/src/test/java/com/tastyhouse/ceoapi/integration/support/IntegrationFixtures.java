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
        "PAYMENT_BENEFIT_SETTLEMENT",
        "PAYMENT",
        "ORDERS",
        "POINT_HISTORY",
        "POINT",
        "RESERVATION",
        "RESERVATION_SLOT",
        "SHOP_CHANGE_HISTORY",
        "SHOP_DELIVERY_TIP_REGION",
        "SHOP_DELIVERY_TIP_TIER",
        "SHOP_DELIVERY_TIP_SETTING",
        "SHOP_DELIVERY_AREA",
        "ADMIN_DONG",
        "SHOP_CLOSED_DAY",
        "SHOP_TEMPORARY_CLOSURE",
        "SHOP_PHONE_NUMBER",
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

    public long insertPendingPayment(long orderId, String paymentMethod, String pgProvider, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_provider, pg_order_id, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            orderId, paymentMethod, "PENDING", amount, pgProvider, pgOrderId, now, now
        );
    }

    public long insertPoint(long memberId, int availablePoints) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO POINT (member_id, available_points, created_at, updated_at) VALUES (?, ?, ?, ?)",
            memberId, availablePoints, now, now
        );
    }

    public long insertAdminDong(String code, String dongName) {
        return insert(
            "INSERT INTO ADMIN_DONG (code, sido_name, sigungu_name, dong_name, is_active) VALUES (?, ?, ?, ?, ?)",
            code, "서울특별시", "강남구", dongName, 1
        );
    }

    public long insertShopDeliveryArea(long shopId, long adminDongId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_AREA (shop_id, admin_dong_id, source, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            shopId, adminDongId, "MANUAL", now, now
        );
    }

    public long insertDeliveryTipTier(long shopId, int tierOrder, int minOrderAmount, int tipAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_TIER (shop_id, tier_order, min_order_amount, tip_amount, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            shopId, tierOrder, minOrderAmount, tipAmount, now, now
        );
    }

    public long insertClosedDay(long shopId, String closedDayType) {
        return insert(
            "INSERT INTO SHOP_CLOSED_DAY (shop_id, closed_day_type) VALUES (?, ?)",
            shopId, closedDayType
        );
    }

    public long insertTemporaryClosure(long shopId, LocalDate startDate, LocalDate endDate) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_TEMPORARY_CLOSURE (shop_id, start_date, end_date, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            shopId, startDate, endDate, now, now
        );
    }

    public long insertPhoneNumber(long shopId, String phoneNumber, boolean primary) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_PHONE_NUMBER (shop_id, phone_number, is_primary, is_virtual, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            shopId, phoneNumber, primary ? 1 : 0, 0, now, now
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
