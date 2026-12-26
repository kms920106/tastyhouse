package com.tastyhouse.adminapi.integration.shop;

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

class ApprovalRequestRaceIntegrationTest extends IntegrationTestSupport {

    private static final String SHOP_IMAGE_APPROVE_PATH = "/api/shops/v1/image-change-requests/{requestId}/approve";
    private static final String PRODUCT_IMAGE_APPROVE_PATH = "/api/products/v1/image-change-requests/{id}/approve";
    private static final long REQUESTED_IMAGE_FILE_ID = 1L;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long productId;
    private long shopImageRequestId;
    private long productImageRequestId;
    private String bearer;

    @BeforeEach
    void seedRequests() {
        shopId = fixtures.insertShop("심사 경합 테스트 가게");
        productId = fixtures.insertProduct(shopId, "심사 경합 메뉴", 10_000);
        shopImageRequestId = fixtures.insertPendingShopThumbnailRequest(shopId, REQUESTED_IMAGE_FILE_ID);
        productImageRequestId = fixtures.insertPendingProductImageRequest(productId, REQUESTED_IMAGE_FILE_ID);
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("A1 점주 취소 대역이 미커밋인 사이 가게 이미지 승인이 요청 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 409 SHOP_IMAGE_CHANGE_REQUEST_NOT_PENDING이고, 취소와 기존 이미지가 유지된다")
    void shopImageApprovalIsRejectedAfterCancel() throws Exception {
        MockHttpServletResponse response = approveShopImageWhileOwnerCancels(true);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"SHOP_IMAGE_CHANGE_REQUEST_NOT_PENDING\"");
        assertThat(shopImageRequestStatus()).isEqualTo("CANCELED");
        assertThat(thumbnailFileId()).isNull();
    }

    @Test
    @DisplayName("A2 대조: 점주 취소 대역이 롤백하면 잠금 대기 뒤 200이고, 요청이 승인되며 가게 이미지가 바뀐다")
    void shopImageApprovalSucceedsAfterCancelRollback() throws Exception {
        MockHttpServletResponse response = approveShopImageWhileOwnerCancels(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(shopImageRequestStatus()).isEqualTo("APPROVED");
        assertThat(thumbnailFileId()).isEqualTo(REQUESTED_IMAGE_FILE_ID);
    }

    @Test
    @DisplayName("A3 다른 관리자의 승인 대역이 미커밋인 사이 메뉴 이미지 승인이 요청 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 400 PRODUCT_IMAGE_CHANGE_REQUEST_NOT_PENDING이고, 메뉴 이미지는 1건이다")
    void productImageApprovalIsRejectedAfterOtherApproval() throws Exception {
        MockHttpServletResponse response = approveProductImageWhileOtherAdminApproves(true);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"PRODUCT_IMAGE_CHANGE_REQUEST_NOT_PENDING\"");
        assertThat(productImageCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("A4 대조: 다른 관리자의 승인 대역이 롤백하면 잠금 대기 뒤 200이고, 요청이 승인되며 메뉴 이미지는 1건이다")
    void productImageApprovalSucceedsAfterOtherApprovalRollback() throws Exception {
        MockHttpServletResponse response = approveProductImageWhileOtherAdminApproves(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(productImageRequestStatus()).isEqualTo("APPROVED");
        assertThat(productImageCount()).isEqualTo(1);
    }

    private MockHttpServletResponse approveShopImageWhileOwnerCancels(boolean commit) throws Exception {
        return approveWhileRivalHoldsRow(
            this::cancelShopImageRequest, SHOP_IMAGE_APPROVE_PATH, shopImageRequestId, commit);
    }

    private MockHttpServletResponse approveProductImageWhileOtherAdminApproves(boolean commit) throws Exception {
        return approveWhileRivalHoldsRow(
            this::approveProductImageRequest, PRODUCT_IMAGE_APPROVE_PATH, productImageRequestId, commit);
    }

    private MockHttpServletResponse approveWhileRivalHoldsRow(
        RivalChange rivalChange,
        String approvePath,
        long requestId,
        boolean commit
    ) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection rival = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            rival.setAutoCommit(false);
            rivalChange.apply(rival);

            pending = executor.submit(() -> approve(approvePath, requestId));
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                rival.commit();
            } else {
                rival.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(rival);
            }
            rival.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse approve(String path, long requestId) throws Exception {
        return mockMvc.perform(patch(path, requestId)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private void cancelShopImageRequest(Connection connection) throws SQLException {
        lockAndChangeStatus(connection, "SHOP_IMAGE_CHANGE_REQUEST", shopImageRequestId, "CANCELED");
    }

    private void approveProductImageRequest(Connection connection) throws SQLException {
        lockAndChangeStatus(connection, "PRODUCT_IMAGE_CHANGE_REQUEST", productImageRequestId, "APPROVED");
        try (PreparedStatement insert = connection.prepareStatement(
            "INSERT INTO PRODUCT_IMAGE (product_id, sort, is_visible, image_file_id, created_at, updated_at) "
                + "VALUES (?, 0, 1, ?, NOW(), NOW())")) {
            insert.setLong(1, productId);
            insert.setLong(2, REQUESTED_IMAGE_FILE_ID);
            assertThat(insert.executeUpdate()).isEqualTo(1);
        }
    }

    private static void lockAndChangeStatus(Connection connection, String table, long requestId, String status)
        throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM " + table + " WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement("UPDATE " + table + " SET status = ? WHERE id = ?")) {
            lock.setLong(1, requestId);
            lock.executeQuery().close();
            update.setString(1, status);
            update.setLong(2, requestId);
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

    private String shopImageRequestStatus() {
        return jdbc.queryForObject(
            "SELECT status FROM SHOP_IMAGE_CHANGE_REQUEST WHERE id = ?", String.class, shopImageRequestId);
    }

    private String productImageRequestStatus() {
        return jdbc.queryForObject(
            "SELECT status FROM PRODUCT_IMAGE_CHANGE_REQUEST WHERE id = ?", String.class, productImageRequestId);
    }

    private Long thumbnailFileId() {
        return jdbc.queryForObject("SELECT thumbnail_image_file_id FROM SHOP WHERE id = ?", Long.class, shopId);
    }

    private Integer productImageCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM PRODUCT_IMAGE WHERE product_id = ?", Integer.class, productId);
    }

    @FunctionalInterface
    private interface RivalChange {

        void apply(Connection connection) throws SQLException;
    }
}
