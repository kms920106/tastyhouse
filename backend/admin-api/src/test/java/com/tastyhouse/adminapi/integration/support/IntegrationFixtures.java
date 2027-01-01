package com.tastyhouse.adminapi.integration.support;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

public final class IntegrationFixtures {

    private static final List<String> CLEANUP_TABLES = List.of(
        "PAYMENT_BENEFIT_SETTLEMENT",
        "PAYMENT_REFUND",
        "PAYMENT",
        "ORDERS",
        "POINT_HISTORY",
        "POINT",
        "MEMBER_COUPON",
        "COUPON",
        "BUG_REPORT",
        "POLICY_DOCUMENT",
        "RANK_PRIZE",
        "RANK_PERIOD",
        "MEMBER_WITHDRAWAL",
        "SHOP_REQUEST_INDEX",
        "SHOP_STORE_PRICE_VERIFICATION_ITEM",
        "SHOP_STORE_PRICE_VERIFICATION",
        "SHOP_IMAGE_CHANGE_REQUEST",
        "PRODUCT_IMAGE_CHANGE_REQUEST",
        "PRODUCT_IMAGE",
        "PRODUCT_OPTION_GROUP_LINK",
        "PRODUCT_OPTION_GROUP",
        "PRODUCT_PRICE",
        "PRODUCT_SHOP_LINK",
        "PRODUCT",
        "SHOP_CHANGE_HISTORY",
        "SHOP_PHONE_NUMBER",
        "SHOP",
        "STATION",
        "MEMBER"
    );
    private static final AtomicInteger PHONE_NUMBER_SEQUENCE = new AtomicInteger();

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
        jdbc.update("DELETE FROM ADMIN WHERE username <> ?", seedUsername);
    }

    public long seedAccountId() {
        return jdbc.queryForObject("SELECT id FROM ADMIN WHERE username = ?", Long.class, seedUsername);
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }

    public long insertAdmin(String username, String encodedPassword, String role, String status) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO ADMIN (username, password, name, role, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            username, encodedPassword, username, role, status, now, now
        );
    }

    public void updateAdminRole(long adminId, String role) {
        jdbc.update("UPDATE ADMIN SET role = ? WHERE id = ?", role, adminId);
    }

    public void updateAdminStatus(long adminId, String status) {
        jdbc.update("UPDATE ADMIN SET status = ? WHERE id = ?", status, adminId);
    }

    public void deleteAdmin(long adminId) {
        jdbc.update("DELETE FROM ADMIN WHERE id = ?", adminId);
    }

    public long insertMember(String username) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER (username, nickname, full_name, gender, phone_number, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            username, username, username, "MALE", nextPhoneNumber(), now, now
        );
    }

    public long insertStation(String name) {
        return insert("INSERT INTO STATION (station_name) VALUES (?)", name);
    }

    public long insertPhoneNumber(long shopId, String phoneNumber, boolean primary) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP_PHONE_NUMBER (shop_id, phone_number, is_primary, is_virtual, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            shopId, phoneNumber, primary ? 1 : 0, 0, now, now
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

    public long insertProduct(long shopId, String name, int originalPrice) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT (shop_id, name, original_price, is_sold_out, is_visible, is_rating_excluded, is_deleted, "
                + "single_serving, sort, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            shopId, name, originalPrice, 0, 1, 0, 0, 0, 1, now, now
        );
    }

    public long insertProductPrice(long productId, int deliveryPrice) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_PRICE (product_id, delivery_price, sort, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            productId, deliveryPrice, 0, now, now
        );
    }

    public long insertProductShopLink(long productId, long shopId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_SHOP_LINK (product_id, shop_id, sort, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            productId, shopId, 0, now, now
        );
    }

    public long insertPendingStorePriceVerification(long shopId, long productId, long productPriceId, int storePrice) {
        LocalDateTime now = LocalDateTime.now();
        long verificationId = insert(
            "INSERT INTO SHOP_STORE_PRICE_VERIFICATION (shop_id, price_list_file_id, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)",
            shopId, 1L, "PENDING", now, now
        );
        insert(
            "INSERT INTO SHOP_STORE_PRICE_VERIFICATION_ITEM (verification_id, product_id, product_price_id, store_price, "
                + "apply_pickup_same_price, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            verificationId, productId, productPriceId, storePrice, 0, now, now
        );
        insert(
            "INSERT INTO SHOP_REQUEST_INDEX (shop_id, request_type, source_request_id, summary, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            shopId, "STORE_PRICE_VERIFICATION", verificationId, "매장가격 인증", "PENDING", now, now
        );
        return verificationId;
    }

    public long insertPendingShopThumbnailRequest(long shopId, long imageFileId) {
        LocalDateTime now = LocalDateTime.now();
        long requestId = insert(
            "INSERT INTO SHOP_IMAGE_CHANGE_REQUEST (shop_id, image_type, image_file_id, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            shopId, "THUMBNAIL", imageFileId, "PENDING", now, now
        );
        insert(
            "INSERT INTO SHOP_REQUEST_INDEX (shop_id, request_type, source_request_id, summary, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            shopId, "THUMBNAIL_CHANGE", requestId, "대표이미지 변경요청", "PENDING", now, now
        );
        return requestId;
    }

    public long insertPendingProductImageRequest(long productId, long imageFileId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_IMAGE_CHANGE_REQUEST (product_id, image_file_id, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)",
            productId, imageFileId, "PENDING", now, now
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

    public long insertInProgressBugReport(long memberId, String title) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO BUG_REPORT (member_id, device, title, content, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            memberId, "integration-device", title, title + " 내용", "IN_PROGRESS", now, now
        );
    }

    public long insertPolicyDocument(String type, String version, boolean current) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO POLICY_DOCUMENT (type, version, title, content, is_current, mandatory, effective_date, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            type, version, type + " " + version, "<p>" + version + "</p>", current ? 1 : 0, 1, now, now, now
        );
    }

    public long insertRankPeriod() {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO RANK_PERIOD (start_at, end_at, is_visible, is_deleted, created_at, updated_at) "
                + "VALUES (?, ?, 1, 0, ?, ?)",
            now, now.plusDays(30), now, now
        );
    }

    public long insertPoint(long memberId, int availablePoints) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO POINT (member_id, available_points, created_at, updated_at) VALUES (?, ?, ?, ?)",
            memberId, availablePoints, now, now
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

    public long insertPendingTossPayment(long orderId, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_provider, pg_order_id, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            orderId, "CREDIT_CARD", "PENDING", amount, "TOSS", pgOrderId, now, now
        );
    }

    public long insertPendingOnSitePayment(long orderId, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_order_id, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
            orderId, "CASH_ON_SITE", "PENDING", amount, pgOrderId, now, now
        );
    }

    public void setEarnedPoint(long orderId, int earnedPoint) {
        jdbc.update("UPDATE ORDERS SET earned_point = ? WHERE id = ?", earnedPoint, orderId);
    }

    public long insertCompletedOnSitePayment(long orderId, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_order_id, approved_at, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            orderId, "CASH_ON_SITE", "COMPLETED", amount, pgOrderId, now, now, now
        );
    }

    public long insertOnSiteEarnSettlement(long paymentId, long memberId, int earnedPoint) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT_BENEFIT_SETTLEMENT (payment_id, settlement_type, status, member_id, used_point, "
                + "earned_point, settled_at, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            paymentId, "ON_SITE_EARN", "COMPLETED", memberId, 0, earnedPoint, now, now, now
        );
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
