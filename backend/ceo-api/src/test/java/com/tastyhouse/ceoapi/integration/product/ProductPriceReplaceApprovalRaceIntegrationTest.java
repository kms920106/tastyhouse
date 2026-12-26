package com.tastyhouse.ceoapi.integration.product;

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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class ProductPriceReplaceApprovalRaceIntegrationTest extends IntegrationTestSupport {

    private static final String PRICES_PATH = "/api/products/v1/{id}/prices";
    private static final int SEEDED_DELIVERY_PRICE = 10_000;
    private static final int APPROVED_STORE_PRICE = 10_000;
    private static final int REQUESTED_DELIVERY_PRICE = 12_000;
    private static final int REQUESTED_STORE_PRICE = 9_000;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long productId;
    private long priceId;
    private String bearer;

    @BeforeEach
    void seedProductPrice() {
        long ceoId = fixtures.insertCeo("price-approval-race-ceo");
        shopId = fixtures.insertShop(ceoId, "매장가 승인 경합 테스트 가게");
        jdbc.update("UPDATE SHOP SET is_store_price_verified = 0 WHERE id = ?", shopId);
        productId = fixtures.insertProduct(shopId, "매장가 승인 경합 메뉴", SEEDED_DELIVERY_PRICE);
        long categoryId = fixtures.insertProductCategory(shopId, "매장가 승인 경합 분류");
        fixtures.insertProductShopLink(productId, shopId, categoryId);
        priceId = fixtures.insertProductPrice(productId, SEEDED_DELIVERY_PRICE);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("A1 매장가 승인 대역이 미커밋인 사이 가격 교체가 가게 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 배달가가 매장가보다 비싸므로 매장가·픽업가와 인증이 함께 해제된다")
    void priceReplaceClearsVerificationAfterApproval() throws Exception {
        MockHttpServletResponse response = requestWhileApprovalHoldsRows(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(price("delivery_price")).isEqualTo(REQUESTED_DELIVERY_PRICE);
        assertThat(price("store_price")).isNull();
        assertThat(price("pickup_price")).isNull();
        assertThat(storePriceVerified()).isZero();
    }

    @Test
    @DisplayName("A2 대조: 매장가 승인 대역이 롤백하면 잠금 대기 뒤 400 PRODUCT_PRICE_STORE_NOT_VERIFIED이고, 가격과 미인증 상태가 그대로다")
    void priceReplaceIsRejectedAfterApprovalRollback() throws Exception {
        MockHttpServletResponse response = requestWhileApprovalHoldsRows(false);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"PRODUCT_PRICE_STORE_NOT_VERIFIED\"");
        assertThat(price("delivery_price")).isEqualTo(SEEDED_DELIVERY_PRICE);
        assertThat(price("store_price")).isNull();
        assertThat(storePriceVerified()).isZero();
    }

    private MockHttpServletResponse requestWhileApprovalHoldsRows(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection admin = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            admin.setAutoCommit(false);
            approveStorePrice(admin);

            pending = executor.submit(this::replacePrices);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                admin.commit();
            } else {
                admin.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(admin);
            }
            admin.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse replacePrices() throws Exception {
        String body = """
            {"shopId":%d,"prices":[{"id":%d,"priceName":"기본","deliveryPrice":%d,"storePrice":%d,"sort":0}]}
            """.formatted(shopId, priceId, REQUESTED_DELIVERY_PRICE, REQUESTED_STORE_PRICE);
        return mockMvc.perform(put(PRICES_PATH, productId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void approveStorePrice(Connection connection) throws SQLException {
        lockRow(connection, "SHOP", shopId);
        lockRow(connection, "PRODUCT_PRICE", priceId);
        try (PreparedStatement shop = connection.prepareStatement(
                 "UPDATE SHOP SET is_store_price_verified = 1 WHERE id = ?");
             PreparedStatement price = connection.prepareStatement(
                 "UPDATE PRODUCT_PRICE SET store_price = ? WHERE id = ?")) {
            shop.setLong(1, shopId);
            assertThat(shop.executeUpdate()).isEqualTo(1);
            price.setInt(1, APPROVED_STORE_PRICE);
            price.setLong(2, priceId);
            assertThat(price.executeUpdate()).isEqualTo(1);
        }
    }

    private static void lockRow(Connection connection, String table, long id) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM " + table + " WHERE id = ? FOR UPDATE")) {
            lock.setLong(1, id);
            lock.executeQuery().close();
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

    private Integer storePriceVerified() {
        return jdbc.queryForObject("SELECT is_store_price_verified FROM SHOP WHERE id = ?", Integer.class, shopId);
    }
}
