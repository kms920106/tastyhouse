package com.tastyhouse.crossapp.support;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;

public final class CrossAppFixtures {

    private static final List<String> CLEANUP_TABLES = List.of(
        "PAYMENT_BENEFIT_SETTLEMENT",
        "PAYMENT_REFUND",
        "PAYMENT",
        "ORDERS",
        "POINT_HISTORY",
        "POINT",
        "MEMBER_COUPON",
        "COUPON"
    );
    private static final Duration POLL_INTERVAL = Duration.ofMillis(100);
    private static final Duration QUIET_PERIOD = Duration.ofSeconds(1);
    private static final AtomicInteger PHONE_NUMBER_SEQUENCE = new AtomicInteger();

    private final JdbcTemplate jdbc;

    CrossAppFixtures(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    void cleanUp() {
        for (String table : CLEANUP_TABLES) {
            jdbc.update("DELETE FROM " + table);
        }
    }

    long insertMember(String username, String encodedPassword) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO MEMBER (username, password, nickname, full_name, gender, phone_number, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            username, encodedPassword, username, username, "MALE", nextPhoneNumber(), now, now
        );
    }

    long insertShop(String name) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO SHOP (station_id, name, latitude, longitude, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?)",
            1L, name, 37.5, 127.0, now, now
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
        int usedPoint,
        int earnedPoint
    ) {
        LocalDateTime now = LocalDateTime.now();
        int totalDiscount = couponDiscount + usedPoint;
        return insert(
            "INSERT INTO ORDERS (member_id, shop_id, order_number, order_method, order_status, orderer_name, orderer_phone, "
                + "total_product_amount, coupon_discount_amount, point_discount_amount, total_discount_amount, final_amount, "
                + "member_coupon_id, used_point, earned_point, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            memberId, shopId, orderNumber, "TAKEOUT", orderStatus, "주문자", "01012345678",
            productAmount, couponDiscount, usedPoint, totalDiscount, productAmount - totalDiscount,
            memberCouponId, usedPoint, earnedPoint, now, now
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

    public long insertPendingCardPayment(long orderId, String pgOrderId, int amount) {
        LocalDateTime now = LocalDateTime.now();
        return insert(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_order_id, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)",
            orderId, "CREDIT_CARD", "PENDING", amount, pgOrderId, now, now
        );
    }

    public String paymentStatus(long paymentId) {
        return jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, paymentId);
    }

    public String orderStatus(long orderId) {
        return jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
    }

    public boolean couponUsed(long memberCouponId) {
        return Boolean.TRUE.equals(
            jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId));
    }

    public int pointBalance(long memberId) {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    public List<Integer> pointHistoryAmounts(long memberId, String pointType, String reason) {
        return jdbc.queryForList(
            "SELECT point_amount FROM POINT_HISTORY WHERE member_id = ? AND point_type = ? AND reason = ? ORDER BY id",
            Integer.class, memberId, pointType, reason
        );
    }

    public List<Map<String, Object>> settlements(long paymentId) {
        return jdbc.queryForList(
            "SELECT settlement_type, status, settled_at FROM PAYMENT_BENEFIT_SETTLEMENT WHERE payment_id = ? ORDER BY id",
            paymentId
        );
    }

    public void awaitSettlementCompleted(long paymentId, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            Integer pending = jdbc.queryForObject(
                "SELECT COUNT(*) FROM PAYMENT_BENEFIT_SETTLEMENT WHERE payment_id = ? AND settlement_type = 'CANCELLATION' "
                    + "AND status = 'COMPLETED'",
                Integer.class, paymentId
            );
            if (pending != null && pending > 0) {
                Thread.sleep(QUIET_PERIOD.toMillis());
                return;
            }
            Thread.sleep(POLL_INTERVAL.toMillis());
        }
        throw new AssertionError(
            "결제 " + paymentId + "의 CANCELLATION 정산 행이 " + timeout.toSeconds() + "초 안에 COMPLETED가 되지 않았다. 현재: "
                + settlements(paymentId));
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
