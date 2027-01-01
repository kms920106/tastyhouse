package com.tastyhouse.adminapi.integration.product;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.adminapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class StorePriceApprovalRaceIntegrationTest extends IntegrationTestSupport {

    private static final String APPROVE_PATH = "/api/shops/v1/store-price-verifications/{id}/approve";
    private static final int SEEDED_DELIVERY_PRICE = 10_000;
    private static final int CHANGED_DELIVERY_PRICE = 11_000;
    private static final int VERIFIED_STORE_PRICE = 12_000;
    private static final int DISCOUNT_PRICE = 8_000;
    private static final int PICKUP_SAME_STORE_PRICE = 7_000;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long productId;
    private long priceId;
    private long verificationId;
    private String bearer;

    @BeforeEach
    void seedVerification() {
        shopId = fixtures.insertShop("매장가 승인 경합 테스트 가게");
        productId = fixtures.insertProduct(shopId, "매장가 승인 경합 메뉴", SEEDED_DELIVERY_PRICE);
        priceId = fixtures.insertProductPrice(productId, SEEDED_DELIVERY_PRICE);
        verificationId = fixtures.insertPendingStorePriceVerification(shopId, productId, priceId, VERIFIED_STORE_PRICE);
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("V1 배달가 변경 대역이 미커밋인 사이 매장가 승인이 가격 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 새 배달가와 승인된 매장가가 모두 남는다")
    void approvalKeepsChangedDeliveryPrice() throws Exception {
        MockHttpServletResponse response = requestWhileOwnerHoldsRow(this::changeDeliveryPrice, true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(price("delivery_price")).isEqualTo(CHANGED_DELIVERY_PRICE);
        assertThat(price("store_price")).isEqualTo(VERIFIED_STORE_PRICE);
    }

    @Test
    @DisplayName("V2 대조: 배달가 변경 대역이 롤백하면 잠금 대기 뒤 200이고, 원래 배달가와 승인된 매장가가 남는다")
    void approvalAfterRollbackKeepsSeededDeliveryPrice() throws Exception {
        MockHttpServletResponse response = requestWhileOwnerHoldsRow(this::changeDeliveryPrice, false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(price("delivery_price")).isEqualTo(SEEDED_DELIVERY_PRICE);
        assertThat(price("store_price")).isEqualTo(VERIFIED_STORE_PRICE);
    }

    @Test
    @DisplayName("V3 할인가 8,000원 저장 대역이 미커밋인 사이 픽업가를 7,000원으로 만드는 승인이 상품 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 400이고, 가격·가게 인증·신청이 그대로다")
    void approvalBelowCommittedDiscountIsRejected() throws Exception {
        applyPickupSamePrice();

        MockHttpServletResponse response = requestWhileOwnerHoldsRow(this::changeDiscountPrice, true);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE\"");
        assertThat(price("store_price")).isNull();
        assertThat(price("pickup_price")).isNull();
        assertThat(isStorePriceVerified()).isFalse();
        assertThat(jdbc.queryForObject(
            "SELECT status FROM SHOP_STORE_PRICE_VERIFICATION WHERE id = ?", String.class, verificationId)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("V4 V3의 대조: 할인가 저장 대역이 롤백하면 잠금 대기 뒤 200이고 픽업가가 7,000원이 된다")
    void approvalAfterDiscountRollbackSucceeds() throws Exception {
        applyPickupSamePrice();

        MockHttpServletResponse response = requestWhileOwnerHoldsRow(this::changeDiscountPrice, false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(price("pickup_price")).isEqualTo(PICKUP_SAME_STORE_PRICE);
        assertThat(isStorePriceVerified()).isTrue();
    }

    private void applyPickupSamePrice() {
        jdbc.update(
            "UPDATE SHOP_STORE_PRICE_VERIFICATION_ITEM SET store_price = ?, apply_pickup_same_price = 1 WHERE verification_id = ?",
            PICKUP_SAME_STORE_PRICE, verificationId);
    }

    private boolean isStorePriceVerified() {
        return jdbc.queryForObject("SELECT is_store_price_verified FROM SHOP WHERE id = ?", Boolean.class, shopId);
    }

    private MockHttpServletResponse requestWhileOwnerHoldsRow(OwnerChange change, boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection owner = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            owner.setAutoCommit(false);
            change.apply(owner);

            pending = executor.submit(this::approve);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                owner.commit();
            } else {
                owner.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(owner);
            }
            owner.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse approve() throws Exception {
        return mockMvc.perform(patch(APPROVE_PATH, verificationId)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private void changeDeliveryPrice(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM PRODUCT_PRICE WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement("UPDATE PRODUCT_PRICE SET delivery_price = ? WHERE id = ?")) {
            lock.setLong(1, priceId);
            lock.executeQuery().close();
            update.setInt(1, CHANGED_DELIVERY_PRICE);
            update.setLong(2, priceId);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private void changeDiscountPrice(Connection connection) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("UPDATE PRODUCT SET discount_price = ? WHERE id = ?")) {
            update.setInt(1, DISCOUNT_PRICE);
            update.setLong(2, productId);
            assertThat(update.executeUpdate()).isEqualTo(1);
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

    private Integer price(String column) {
        return jdbc.queryForObject("SELECT " + column + " FROM PRODUCT_PRICE WHERE id = ?", Integer.class, priceId);
    }

    @FunctionalInterface
    private interface OwnerChange {

        void apply(Connection connection) throws SQLException;
    }
}
