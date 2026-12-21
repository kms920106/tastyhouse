package com.tastyhouse.ceoapi.integration.support;

import java.math.BigDecimal;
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
        "SHOP_DELIVERY_TIP_SCHEDULE",
        "SHOP_DELIVERY_TIP_HOLIDAY",
        "SHOP_DELIVERY_AREA_POLYGON",
        "SHOP_DELIVERY_AREA",
        "ADMIN_DONG",
        "SHOP_CLOSED_DAY",
        "SHOP_TEMPORARY_CLOSURE",
        "SHOP_PHONE_NUMBER",
        "SHOP_BUSINESS_HOUR",
        "SHOP_BREAK_TIME",
        "SHOP_SUSPENSION",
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
        return insertAdminDong(code, dongName, null, null);
    }

    public long insertAdminDong(String code, String dongName, BigDecimal centerLatitude, BigDecimal centerLongitude) {
        return insert(
            "INSERT INTO ADMIN_DONG (code, sido_name, sigungu_name, dong_name, is_active, center_latitude, center_longitude) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            code, "서울특별시", "강남구", dongName, 1, centerLatitude, centerLongitude
        );
    }

    public long insertShopDeliveryArea(long shopId, long adminDongId) {
        return insertShopDeliveryArea(shopId, adminDongId, "MANUAL");
    }

    public long insertShopDeliveryArea(long shopId, long adminDongId, String source) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_AREA (shop_id, admin_dong_id, source, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            shopId, adminDongId, source, now, now
        );
    }

    public long insertDeliveryAreaPolygon(
        long shopId,
        String rings,
        BigDecimal centerLatitude,
        BigDecimal centerLongitude,
        int maxRadiusMeters,
        int ringCount,
        int vertexCount
    ) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_AREA_POLYGON (shop_id, rings, center_latitude, center_longitude, max_radius_meters, "
                + "ring_count, vertex_count, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            shopId, rings, centerLatitude, centerLongitude, maxRadiusMeters, ringCount, vertexCount, now, now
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

    public long insertDeliveryTipSetting(
        long shopId,
        String extraTipType,
        Integer baseDistanceMeters,
        String surchargeUnit,
        Integer surchargeAmount
    ) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_SETTING (shop_id, extra_tip_type, base_distance_meters, surcharge_unit, "
                + "surcharge_amount, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            shopId, extraTipType, baseDistanceMeters, surchargeUnit, surchargeAmount, now, now
        );
    }

    public long insertDeliveryTipRegion(long shopId, long adminDongId, int tipAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_REGION (shop_id, admin_dong_id, tip_amount, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)",
            shopId, adminDongId, tipAmount, now, now
        );
    }

    public long insertDeliveryTipSchedule(long shopId, String dayType, LocalTime startTime, LocalTime endTime, int tipAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_SCHEDULE (shop_id, day_type, start_time, end_time, tip_amount, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            shopId, dayType, startTime, endTime, tipAmount, now, now
        );
    }

    public long insertDeliveryTipHoliday(long shopId, int tipAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_HOLIDAY (shop_id, tip_amount, created_at, updated_at) VALUES (?, ?, ?, ?)",
            shopId, tipAmount, now, now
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

    public long insertBusinessHour(long shopId, String dayType, LocalTime openTime, LocalTime closeTime) {
        return insert(
            "INSERT INTO SHOP_BUSINESS_HOUR (shop_id, day_type, open_time, close_time, is_closed, is_open_24_hours) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            shopId, dayType, openTime, closeTime, 0, 0
        );
    }

    public long insertBreakTime(long shopId, String dayType, LocalTime startTime, LocalTime endTime) {
        return insert(
            "INSERT INTO SHOP_BREAK_TIME (shop_id, day_type, start_time, end_time) VALUES (?, ?, ?, ?)",
            shopId, dayType, startTime, endTime
        );
    }

    public long insertSuspension(long shopId, String reason, LocalDateTime startAt, LocalDateTime endAt) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_SUSPENSION (shop_id, reason, start_at, end_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?)",
            shopId, reason, startAt, endAt, now, now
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
