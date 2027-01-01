package com.tastyhouse.batch.integration.support;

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
        "TOSS_PAYMENT_RECORD",
        "PAYMENT_BENEFIT_SETTLEMENT",
        "PAYMENT_REFUND",
        "PAYMENT",
        "ORDER_PRODUCT_OPTION",
        "ORDER_PRODUCT",
        "ORDERS",
        "MEMBER_REFERRAL",
        "POINT_HISTORY",
        "POINT",
        "MEMBER_COUPON",
        "COUPON",
        "REVIEW",
        "PRODUCT_OPTION",
        "PRODUCT_OPTION_GROUP_LINK",
        "PRODUCT_OPTION_GROUP",
        "PRODUCT_BBQ",
        "PRODUCT",
        "SHOP",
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

    public long insertMember(String username) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER (username, nickname, full_name, gender, phone_number, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            username, username, username, "MALE", nextPhoneNumber(), now, now
        );
    }

    public long insertMemberReferral(long referrerId, long refereeId, String status, LocalDateTime createdAt) {
        return insert(
            "INSERT INTO MEMBER_REFERRAL (referrer_id, referee_id, status, created_at, updated_at) VALUES (?, ?, ?, ?, ?)",
            referrerId, refereeId, status, createdAt, createdAt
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

    public long insertReview(long shopId, double totalRating, boolean hidden) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO REVIEW (shop_id, product_id, member_id, content, total_rating, is_hidden, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            shopId, 1L, 1L, "배치 통합 테스트 리뷰", totalRating, hidden, now, now
        );
    }

    public long insertSoldOutProduct(
        long shopId,
        String name,
        int originalPrice,
        int discountPrice,
        LocalDateTime soldOutUntil
    ) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT (shop_id, name, original_price, discount_price, is_sold_out, sold_out_until, is_visible, "
                + "is_rating_excluded, is_deleted, single_serving, sort, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            shopId, name, originalPrice, discountPrice, 1, soldOutUntil, 1, 0, 0, 0, 1, now, now
        );
    }

    public long insertProductBbq(long productId, long bbqMenuId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_BBQ (product_id, bbq_menu_id, is_options_synced, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?)",
            productId, bbqMenuId, 0, now, now
        );
    }

    public long insertProductOptionGroup(long productId, String name) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_OPTION_GROUP (product_id, name, is_required, is_multiple_select, group_type, sort, "
                + "is_visible, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            productId, name, 0, 0, "NORMAL", 0, 1, now, now
        );
    }

    public long insertSoldOutProductOption(
        long optionGroupId,
        String name,
        int additionalPrice,
        LocalDateTime soldOutUntil
    ) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PRODUCT_OPTION (option_group_id, name, additional_price, sort, is_sold_out, sold_out_until, is_visible, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            optionGroupId, name, additionalPrice, 0, 1, soldOutUntil, 1, now, now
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

    public long insertUsedMemberCoupon(long memberId, long couponId) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER_COUPON (member_id, coupon_id, is_used, used_at, expired_at, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            memberId, couponId, true, now, now.plusYears(1), now, now
        );
    }

    public long insertPoint(long memberId, int availablePoints) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO POINT (member_id, available_points, created_at, updated_at) VALUES (?, ?, ?, ?)",
            memberId, availablePoints, now, now
        );
    }

    public long insertOrder(
        long memberId,
        long shopId,
        String orderNumber,
        String orderStatus,
        int finalAmount,
        LocalDateTime createdAt
    ) {
        return insert(
            "INSERT INTO ORDERS (member_id, shop_id, order_number, order_method, order_status, orderer_name, orderer_phone, "
                + "total_product_amount, final_amount, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, shopId, orderNumber, "TAKEOUT", orderStatus, "주문자", "01012345678",
            finalAmount, finalAmount, createdAt, createdAt
        );
    }

    public void setOrderBenefits(long orderId, long memberCouponId, int usedPoint) {
        jdbc.update(
            "UPDATE ORDERS SET member_coupon_id = ?, used_point = ? WHERE id = ?",
            memberCouponId, usedPoint, orderId
        );
    }

    public long insertPayment(
        long orderId,
        String status,
        String method,
        String pgProvider,
        String pgOrderId,
        int amount,
        LocalDateTime createdAt
    ) {
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_provider, pg_order_id, "
                + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            orderId, method, status, amount, pgProvider, pgOrderId, createdAt, createdAt
        );
    }

    public void setReconcileSchedule(long paymentId, int attemptCount, LocalDateTime nextAt) {
        jdbc.update(
            "UPDATE PAYMENT SET reconcile_attempt_count = ?, reconcile_next_at = ? WHERE id = ?",
            attemptCount, nextAt, paymentId
        );
    }

    public long insertSettlement(
        long paymentId,
        String type,
        String status,
        long memberId,
        Long memberCouponId,
        int usedPoint,
        int earnedPoint,
        LocalDateTime createdAt
    ) {
        return insert(
            "INSERT INTO PAYMENT_BENEFIT_SETTLEMENT (payment_id, settlement_type, status, member_id, member_coupon_id, "
                + "used_point, earned_point, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
            paymentId, type, status, memberId, memberCouponId, usedPoint, earnedPoint, createdAt, createdAt
        );
    }

    public void setSettlementRetryNextAt(long settlementId, LocalDateTime nextAt) {
        jdbc.update("UPDATE PAYMENT_BENEFIT_SETTLEMENT SET retry_next_at = ? WHERE id = ?", nextAt, settlementId);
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
