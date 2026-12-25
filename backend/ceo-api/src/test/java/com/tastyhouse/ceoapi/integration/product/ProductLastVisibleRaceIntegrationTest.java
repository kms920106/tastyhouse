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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class ProductLastVisibleRaceIntegrationTest extends IntegrationTestSupport {

    private static final String HIDE_PATH = "/api/products/v1/availability/hidden";
    private static final String DELETE_PATH = "/api/products/v1";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long firstProductId;
    private long lastProductId;
    private String bearer;

    @BeforeEach
    void seedProducts() {
        long ceoId = fixtures.insertCeo("last-visible-race-ceo");
        shopId = fixtures.insertShop(ceoId, "마지막 노출 메뉴 경합 테스트 가게");
        long categoryId = fixtures.insertProductCategory(shopId, "대표 메뉴");
        firstProductId = insertRepresentativeProduct("먼저 숨겨지는 메뉴", categoryId);
        lastProductId = insertRepresentativeProduct("마지막 노출 메뉴", categoryId);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("H1 두 메뉴 중 하나를 숨기는 대역이 커밋된 뒤 같은 두 메뉴를 숨기면, 마지막 노출 메뉴는 거절되고 노출이 유지된다")
    void hideKeepsLastVisibleProduct() throws Exception {
        MockHttpServletResponse response = requestWhileOtherChanges(patch(HIDE_PATH), "is_visible = 0");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("PRODUCT_LAST_REPRESENTATIVE_CANNOT_HIDE");
        assertLastProductRemains();
    }

    @Test
    @DisplayName("H2 두 메뉴 중 하나를 삭제하는 대역이 커밋된 뒤 같은 두 메뉴를 삭제하면, 마지막 노출 메뉴는 거절되고 남는다")
    void deleteKeepsLastVisibleProduct() throws Exception {
        MockHttpServletResponse response = requestWhileOtherChanges(delete(DELETE_PATH), "is_deleted = 1");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("PRODUCT_LAST_REPRESENTATIVE_CANNOT_HIDE");
        assertLastProductRemains();
    }

    @Test
    @DisplayName("H3 대표가 아닌 두 메뉴도 겹쳐 숨기면 마지막 노출 메뉴는 거절되고 노출이 유지된다")
    void hideKeepsLastVisibleNonRepresentativeProduct() throws Exception {
        jdbc.update("UPDATE PRODUCT SET is_representative = 0 WHERE shop_id = ?", shopId);

        MockHttpServletResponse response = requestWhileOtherChanges(patch(HIDE_PATH), "is_visible = 0");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("PRODUCT_LAST_VISIBLE_CANNOT_HIDE");
        assertLastProductRemains();
    }

    private MockHttpServletResponse requestWhileOtherChanges(
        MockHttpServletRequestBuilder request,
        String change
    ) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection other = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            other.setAutoCommit(false);
            changeFirstProduct(other, change);

            pending = executor.submit(() -> send(request));
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            other.commit();
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(other);
            }
            other.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
        String body = """
            {"shopId":%d,"productIds":[%d,%d]}
            """.formatted(shopId, firstProductId, lastProductId);
        return mockMvc.perform(request
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void changeFirstProduct(Connection connection, String change) throws SQLException {
        try (PreparedStatement update = connection.prepareStatement("UPDATE PRODUCT SET " + change + " WHERE id = ?")) {
            update.setLong(1, firstProductId);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private long insertRepresentativeProduct(String name, long categoryId) {
        long productId = fixtures.insertProduct(shopId, name, 15_000);
        jdbc.update("UPDATE PRODUCT SET is_representative = 1 WHERE id = ?", productId);
        fixtures.insertProductShopLink(productId, shopId, categoryId);
        return productId;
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

    private void assertLastProductRemains() {
        Integer remaining = jdbc.queryForObject(
            "SELECT COUNT(*) FROM PRODUCT WHERE id = ? AND is_visible = 1 AND is_deleted = 0", Integer.class, lastProductId);
        assertThat(remaining).isEqualTo(1);
    }
}
