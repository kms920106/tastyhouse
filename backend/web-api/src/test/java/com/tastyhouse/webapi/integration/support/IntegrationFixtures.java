package com.tastyhouse.webapi.integration.support;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

public final class IntegrationFixtures {

    private static final List<String> CLEANUP_TABLES = List.of(
        "TOSS_PAYMENT_RECORD",
        "PAYMENT_BENEFIT_SETTLEMENT",
        "PAYMENT_REFUND",
        "PAYMENT",
        "SHOP_REQUEST_INDEX",
        "REVIEW_BLIND_REQUEST",
        "REVIEW_IMAGE",
        "REVIEW_TAG",
        "REVIEW",
        "MENU_REVIEW",
        "ORDER_PRODUCT_OPTION",
        "ORDER_PRODUCT",
        "ORDERS",
        "POINT_HISTORY",
        "POINT",
        "MEMBER_COUPON",
        "COUPON",
        "PRODUCT_OPTION_GROUP_LINK",
        "PRODUCT_OPTION",
        "PRODUCT_OPTION_GROUP",
        "PRODUCT_PRICE",
        "PRODUCT_SHOP_LINK",
        "PRODUCT",
        "RESERVATION",
        "RESERVATION_SLOT",
        "SHOP_ORDER_METHOD",
        "SHOP_DELIVERY_TIP_REGION",
        "SHOP_DELIVERY_TIP_TIER",
        "SHOP_DELIVERY_TIP_SETTING",
        "SHOP_DELIVERY_AREA",
        "MEMBER_DELIVERY_ADDRESS",
        "MEMBER_WITHDRAWAL",
        "MEMBER_SOCIAL_ACCOUNT",
        "ADMIN_DONG",
        "SHOP_BREAK_TIME",
        "SHOP_BUSINESS_HOUR",
        "SHOP_SUSPENSION",
        "SHOP",
        "STATION",
        "MEMBER"
    );
    private static final AtomicInteger PHONE_NUMBER_SEQUENCE = new AtomicInteger();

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
            username, username, username, "MALE", nextPhoneNumber(), now, now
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

    public long insertStation(String stationName) {
        return insert("INSERT INTO STATION (station_name) VALUES (?)", stationName);
    }

    public long insertShop(String name, long stationId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP (station_id, name, latitude, longitude, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            stationId, name, 37.5, 127.0, now, now
        );
    }

    public long insertShopOrderMethod(long shopId, String orderMethod) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_ORDER_METHOD (shop_id, order_method, created_at, updated_at) VALUES (?, ?, ?, ?)",
            shopId, orderMethod, now, now
        );
    }

    public long insertDailyOpen24Hours(long shopId) {
        return insert(
            "INSERT INTO SHOP_BUSINESS_HOUR (shop_id, day_type, is_closed, is_open_24_hours) VALUES (?, ?, ?, ?)",
            shopId, "DAILY", false, true
        );
    }

    public long insertDailyBreakTime(long shopId, LocalTime startTime, LocalTime endTime) {
        return insert(
            "INSERT INTO SHOP_BREAK_TIME (shop_id, day_type, start_time, end_time) VALUES (?, ?, ?, ?)",
            shopId, "DAILY", startTime, endTime
        );
    }

    public long insertShopSuspension(long shopId, String orderMethod, LocalDateTime startAt, LocalDateTime endAt) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_SUSPENSION (shop_id, reason, order_method, start_at, end_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            shopId, "SHOP_CIRCUMSTANCE", orderMethod, startAt, endAt, now, now
        );
    }

    public void setScheduledOrderEnabled(long shopId, boolean enabled) {
        jdbc.update("UPDATE SHOP SET scheduled_order_enabled = ? WHERE id = ?", enabled, shopId);
    }

    public void setShopHidden(long shopId) {
        jdbc.update("UPDATE SHOP SET is_hidden = 1 WHERE id = ?", shopId);
    }

    public long insertProduct(long shopId, String name, int price) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT (shop_id, name, original_price, sort, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            shopId, name, price, 0, now, now
        );
    }

    public long insertProductPrice(long productId, int deliveryPrice) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_PRICE (product_id, delivery_price, sort, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)",
            productId, deliveryPrice, 0, now, now
        );
    }

    public long insertOptionGroup(long ownerProductId, String name) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_OPTION_GROUP (product_id, name, is_required, is_multiple_select, group_type, sort, "
                + "is_visible, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            ownerProductId, name, false, false, "NORMAL", 0, true, now, now
        );
    }

    public long insertOption(long optionGroupId, String name, int additionalPrice) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_OPTION (option_group_id, name, additional_price, sort, is_sold_out, is_visible, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            optionGroupId, name, additionalPrice, 0, false, true, now, now
        );
    }

    public long insertCupDepositOptionGroup(long ownerProductId, String name) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_OPTION_GROUP (product_id, name, is_required, is_multiple_select, min_select, max_select, "
                + "group_type, sort, is_visible, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            ownerProductId, name, false, false, 0, 1, "CUP_DEPOSIT", 0, true, now, now
        );
    }

    public long insertPersonalCupOption(long optionGroupId, String name, int personalCupDiscountAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_OPTION (option_group_id, name, additional_price, personal_cup_discount_amount, sort, "
                + "is_sold_out, is_visible, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            optionGroupId, name, 0, personalCupDiscountAmount, 0, false, true, now, now
        );
    }

    public long linkOptionGroup(long productId, long optionGroupId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_OPTION_GROUP_LINK (product_id, option_group_id, sort, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)",
            productId, optionGroupId, 0, now, now
        );
    }

    public long insertAmountCoupon(String name, int discountAmount) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startAt = now.minusYears(1);
        LocalDateTime endAt = now.plusYears(1);
        return insert(
            "INSERT INTO COUPON (name, discount_type, discount_amount, min_order_amount, "
                + "issue_start_at, issue_end_at, use_start_at, use_end_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            name, "AMOUNT", discountAmount, 0, startAt, endAt, startAt, endAt, now, now
        );
    }

    public long insertRateCoupon(String name, int rate, Integer maxDiscountAmount) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startAt = now.minusYears(1);
        LocalDateTime endAt = now.plusYears(1);
        return insert(
            "INSERT INTO COUPON (name, discount_type, discount_amount, max_discount_amount, min_order_amount, "
                + "issue_start_at, issue_end_at, use_start_at, use_end_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            name, "RATE", rate, maxDiscountAmount, 0, startAt, endAt, startAt, endAt, now, now
        );
    }

    public long insertUnusedMemberCoupon(long memberId, long couponId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER_COUPON (member_id, coupon_id, is_used, expired_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            memberId, couponId, false, now.plusYears(1), now, now
        );
    }

    public void setCouponMinOrderAmount(long couponId, int minOrderAmount) {
        jdbc.update("UPDATE COUPON SET min_order_amount = ? WHERE id = ?", minOrderAmount, couponId);
    }

    public void setCouponDeleted(long couponId) {
        jdbc.update("UPDATE COUPON SET is_deleted = 1 WHERE id = ?", couponId);
    }

    public void setCouponUseStartAt(long couponId, LocalDateTime useStartAt) {
        jdbc.update("UPDATE COUPON SET use_start_at = ? WHERE id = ?", useStartAt, couponId);
    }

    public void setMemberCouponExpiredAt(long memberCouponId, LocalDateTime expiredAt) {
        jdbc.update("UPDATE MEMBER_COUPON SET expired_at = ? WHERE id = ?", expiredAt, memberCouponId);
    }

    public void setShopMinOrderAmount(long shopId, int minOrderAmount) {
        jdbc.update("UPDATE SHOP SET min_order_amount = ? WHERE id = ?", minOrderAmount, shopId);
    }

    public void setProductDiscountPrice(long productId, int discountPrice) {
        jdbc.update("UPDATE PRODUCT SET discount_price = ? WHERE id = ?", discountPrice, productId);
    }

    public long insertPoint(long memberId, int availablePoints) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO POINT (member_id, available_points, created_at, updated_at) VALUES (?, ?, ?, ?)",
            memberId, availablePoints, now, now
        );
    }

    public long insertPendingOrder(long memberId, long shopId, String orderNumber, int finalAmount) {
        return insertOrder(memberId, shopId, orderNumber, "PENDING", finalAmount);
    }

    public long insertOrder(long memberId, long shopId, String orderNumber, String orderStatus, int finalAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO ORDERS (member_id, shop_id, order_number, order_method, order_status, orderer_name, orderer_phone, "
                + "total_product_amount, final_amount, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, shopId, orderNumber, "TAKEOUT", orderStatus, "주문자", "01012345678",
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

    public long insertUsedMemberCoupon(long memberId, long couponId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER_COUPON (member_id, coupon_id, is_used, used_at, expired_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            memberId, couponId, true, now, now.plusYears(1), now, now
        );
    }

    public long insertPointUseHistory(long memberId, int usedPoint) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO POINT_HISTORY (member_id, point_type, point_amount, reason, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            memberId, "USE", -usedPoint, "주문 결제 사용", now, now
        );
    }

    public long insertUsedBenefits(long memberId, String couponName, int couponDiscount, int usedPoint, int pointBalanceAfterUse) {
        long couponId = insertAmountCoupon(couponName, couponDiscount);
        long memberCouponId = insertUsedMemberCoupon(memberId, couponId);
        insertPoint(memberId, pointBalanceAfterUse);
        insertPointUseHistory(memberId, usedPoint);
        return memberCouponId;
    }

    public long insertAwaitingPgPayment(long orderId, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_provider, pg_order_id, "
                + "pg_attempt_token, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            orderId, "CREDIT_CARD", "PENDING", amount, "TOSS", pgOrderId, UUID.randomUUID().toString(), now, now
        );
    }

    public long insertDiscountedOrder(
        long memberId,
        long shopId,
        String orderNumber,
        String orderStatus,
        int productAmount,
        long memberCouponId,
        int couponDiscount,
        int usedPoint
    ) {
        LocalDateTime now = LocalDateTime.now();
        int totalDiscount = couponDiscount + usedPoint;
        return insert(
            "INSERT INTO ORDERS (member_id, shop_id, order_number, order_method, order_status, orderer_name, orderer_phone, "
                + "total_product_amount, coupon_discount_amount, point_discount_amount, total_discount_amount, final_amount, "
                + "member_coupon_id, used_point, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, shopId, orderNumber, "TAKEOUT", orderStatus, "주문자", "01012345678",
            productAmount, couponDiscount, usedPoint, totalDiscount, productAmount - totalDiscount,
            memberCouponId, usedPoint, now, now
        );
    }

    public long insertCompletedTossPayment(long orderId, String pgTid, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_provider, pg_tid, pg_order_id, "
                + "approved_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            orderId, "CREDIT_CARD", "COMPLETED", amount, "TOSS", pgTid, pgOrderId, now, now, now
        );
    }

    public void setCancelClaimedUntil(long paymentId, LocalDateTime claimedUntil) {
        jdbc.update("UPDATE PAYMENT SET cancel_claimed_until = ? WHERE id = ?", claimedUntil, paymentId);
    }

    public long insertPendingOnSitePayment(long orderId, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_order_id, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            orderId, "CASH_ON_SITE", "PENDING", amount, pgOrderId, now, now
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

    public long insertAdminDong(String code, String dongName) {
        return insert(
            "INSERT INTO ADMIN_DONG (code, sido_name, sigungu_name, dong_name, is_active) VALUES (?, ?, ?, ?, ?)",
            code, "서울특별시", "종로구", dongName, true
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

    public long insertDistanceTipSetting(long shopId, int baseDistanceMeters, String surchargeUnit, int surchargeAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_SETTING (shop_id, extra_tip_type, base_distance_meters, surcharge_unit, "
                + "surcharge_amount, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            shopId, "DISTANCE", baseDistanceMeters, surchargeUnit, surchargeAmount, now, now
        );
    }

    public long insertRegionTipSetting(long shopId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_SETTING (shop_id, extra_tip_type, created_at, updated_at) VALUES (?, ?, ?, ?)",
            shopId, "REGION", now, now
        );
    }

    public long insertRegionTip(long shopId, long adminDongId, int tipAmount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_DELIVERY_TIP_REGION (shop_id, admin_dong_id, tip_amount, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)",
            shopId, adminDongId, tipAmount, now, now
        );
    }

    public long insertMemberDeliveryAddress(long memberId, Long adminDongId, double latitude, double longitude) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER_DELIVERY_ADDRESS (member_id, road_address, admin_dong_id, latitude, longitude, is_default, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, "서울특별시 종로구 테스트로 1", adminDongId, latitude, longitude, false, now, now
        );
    }

    public long insertOrderProduct(long orderId, long productId, String name, int price) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO ORDER_PRODUCT (order_id, product_id, name, quantity, original_price, total_price, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            orderId, productId, name, 1, price, price, now, now
        );
    }

    public long insertReview(long memberId, long shopId, long productId, String content, int rating) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO REVIEW (shop_id, product_id, member_id, content, total_rating, taste_rating, amount_rating, "
                + "price_rating, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            shopId, productId, memberId, content, (double) rating, (double) rating, (double) rating, (double) rating, now, now
        );
    }

    public long insertMenuReview(long memberId, long shopId, long productId, long orderId, long orderProductId, int rating) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MENU_REVIEW (member_id, shop_id, product_id, order_id, order_product_id, rating, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, shopId, productId, orderId, orderProductId, rating, now, now
        );
    }

    public long insertApprovedReviewBlindRequest(long reviewId, long shopId, long ceoId) {
        LocalDateTime now = LocalDateTime.now();
        long requestId = insert(
            "INSERT INTO REVIEW_BLIND_REQUEST (review_id, shop_id, ceo_id, reason, status, blind_until, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            reviewId, shopId, ceoId, "PROFANITY", "APPROVED", now.plusDays(30), now, now
        );
        insert(
            "INSERT INTO SHOP_REQUEST_INDEX (shop_id, request_type, source_request_id, summary, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            shopId, "REVIEW_BLIND", requestId, "통합 테스트 게시중단 요청", "APPROVED", now, now
        );
        return requestId;
    }

    private static String nextPhoneNumber() {
        return String.format("010%08d", PHONE_NUMBER_SEQUENCE.incrementAndGet());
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
