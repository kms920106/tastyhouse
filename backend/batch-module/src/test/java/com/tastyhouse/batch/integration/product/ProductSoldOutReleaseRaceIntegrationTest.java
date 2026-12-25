package com.tastyhouse.batch.integration.product;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tastyhouse.application.productsoldout.port.in.ReleaseExpiredSoldOutUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;
import com.tastyhouse.batch.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;

class ProductSoldOutReleaseRaceIntegrationTest extends IntegrationTestSupport {

    private static final int SEEDED_DISCOUNT_PRICE = 9_000;
    private static final int CHANGED_DISCOUNT_PRICE = 12_000;
    private static final int SEEDED_ADDITIONAL_PRICE = 500;
    private static final int CHANGED_ADDITIONAL_PRICE = 1_500;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private ReleaseExpiredSoldOutUseCase releaseExpiredSoldOutUseCase;

    private long productId;
    private long optionId;

    @BeforeEach
    void seedExpiredSoldOut() {
        LocalDateTime anHourAgo = LocalDateTime.now().minusHours(1);
        long shopId = fixtures.insertShop("품절 자동해제 경합 테스트 가게");
        productId = fixtures.insertSoldOutProduct(shopId, "품절 메뉴", 15_000, SEEDED_DISCOUNT_PRICE, anHourAgo);
        long optionGroupId = fixtures.insertProductOptionGroup(productId, "품절 옵션 묶음");
        optionId = fixtures.insertSoldOutProductOption(optionGroupId, "품절 옵션", SEEDED_ADDITIONAL_PRICE, anHourAgo);
    }

    @Test
    @DisplayName("R1 점주 대역이 메뉴 할인가와 옵션 추가금을 바꾸고 미커밋인 사이 배치가 돌면, 배치는 잠금을 기다렸다가(LOCK WAIT 관측) 커밋된 할인가·추가금을 남기고 품절만 푼다")
    void releaseKeepsPricesChangedByOwner() throws Exception {
        releaseWhileOwnerHoldsRows(this::changePrices, true);

        assertThat(discountPrice()).isEqualTo(CHANGED_DISCOUNT_PRICE);
        assertThat(additionalPrice()).isEqualTo(CHANGED_ADDITIONAL_PRICE);
        assertReleased("PRODUCT", productId);
        assertReleased("PRODUCT_OPTION", optionId);
    }

    @Test
    @DisplayName("R2 점주 대역이 품절 기한을 내일로 연장하고 미커밋인 사이 배치가 돌면, 배치는 잠금을 기다렸다가 만료를 다시 판정해 품절을 풀지 않는다")
    void releaseSkipsSoldOutExtendedByOwner() throws Exception {
        LocalDateTime tomorrow = LocalDateTime.now().plusDays(1).truncatedTo(ChronoUnit.SECONDS);

        releaseWhileOwnerHoldsRows(connection -> extendSoldOut(connection, tomorrow), true);

        assertStillSoldOutUntil("PRODUCT", productId, tomorrow);
        assertStillSoldOutUntil("PRODUCT_OPTION", optionId, tomorrow);
    }

    @Test
    @DisplayName("R3 대조: 점주 대역이 가격을 바꿨다가 롤백하면, 배치는 잠금을 기다린 뒤 원래 가격을 두고 품절을 푼다")
    void releaseProceedsAfterOwnerRollsBack() throws Exception {
        releaseWhileOwnerHoldsRows(this::changePrices, false);

        assertThat(discountPrice()).isEqualTo(SEEDED_DISCOUNT_PRICE);
        assertThat(additionalPrice()).isEqualTo(SEEDED_ADDITIONAL_PRICE);
        assertReleased("PRODUCT", productId);
        assertReleased("PRODUCT_OPTION", optionId);
    }

    private void releaseWhileOwnerHoldsRows(OwnerChange change, boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection owner = openAppUserConnection();
        Future<?> job = null;
        boolean finished = false;
        try {
            owner.setAutoCommit(false);
            lockForUpdate(owner, "SELECT id FROM PRODUCT WHERE id = ? FOR UPDATE", productId);
            lockForUpdate(owner, "SELECT id FROM PRODUCT_OPTION WHERE id = ? FOR UPDATE", optionId);
            change.apply(owner);

            job = executor.submit(() -> releaseExpiredSoldOutUseCase.releaseExpiredSoldOut());
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                owner.commit();
            } else {
                owner.rollback();
            }
            finished = true;

            job.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(owner);
            }
            owner.close();
            awaitQuietly(job);
            executor.shutdownNow();
        }
    }

    private void changePrices(Connection connection) throws SQLException {
        update(connection, "UPDATE PRODUCT SET discount_price = ? WHERE id = ?", CHANGED_DISCOUNT_PRICE, productId);
        update(connection, "UPDATE PRODUCT_OPTION SET additional_price = ? WHERE id = ?", CHANGED_ADDITIONAL_PRICE, optionId);
    }

    private void extendSoldOut(Connection connection, LocalDateTime until) throws SQLException {
        Timestamp soldOutUntil = Timestamp.valueOf(until);
        update(connection, "UPDATE PRODUCT SET sold_out_until = ? WHERE id = ?", soldOutUntil, productId);
        update(connection, "UPDATE PRODUCT_OPTION SET sold_out_until = ? WHERE id = ?", soldOutUntil, optionId);
    }

    private static void update(Connection connection, String sql, Object value, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, value);
            statement.setLong(2, id);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
    }

    private static void lockForUpdate(Connection connection, String sql, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.executeQuery().close();
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitQuietly(Future<?> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private void assertReleased(String table, long id) {
        assertThat(soldOut(table, id)).isFalse();
        assertThat(soldOutUntil(table, id)).isNull();
    }

    private void assertStillSoldOutUntil(String table, long id, LocalDateTime expected) {
        assertThat(soldOut(table, id)).isTrue();
        assertThat(soldOutUntil(table, id)).isEqualTo(Timestamp.valueOf(expected));
    }

    private boolean soldOut(String table, long id) {
        return Boolean.TRUE.equals(
            jdbc.queryForObject("SELECT is_sold_out FROM " + table + " WHERE id = ?", Boolean.class, id)
        );
    }

    private Timestamp soldOutUntil(String table, long id) {
        return jdbc.queryForObject("SELECT sold_out_until FROM " + table + " WHERE id = ?", Timestamp.class, id);
    }

    private int discountPrice() {
        return jdbc.queryForObject("SELECT discount_price FROM PRODUCT WHERE id = ?", Integer.class, productId);
    }

    private int additionalPrice() {
        return jdbc.queryForObject("SELECT additional_price FROM PRODUCT_OPTION WHERE id = ?", Integer.class, optionId);
    }

    @FunctionalInterface
    private interface OwnerChange {

        void apply(Connection connection) throws SQLException;
    }
}
