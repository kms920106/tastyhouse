package com.tastyhouse.ceoapi.integration.shop;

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

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class ShopRequestCancelRaceIntegrationTest extends IntegrationTestSupport {

    private static final String CANCEL_PATH = "/api/shops/v1/{id}/requests/{requestId}/cancel";
    private static final long REQUESTED_IMAGE_FILE_ID = 1L;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long imageRequestId;
    private long requestIndexId;
    private String bearer;

    @BeforeEach
    void seedRequest() {
        long ceoId = fixtures.insertCeo("cancel-race-ceo");
        shopId = fixtures.insertShop(ceoId, "요청 취소 경합 테스트 가게");
        imageRequestId = fixtures.insertImageChangeRequest(shopId, "THUMBNAIL", "PENDING");
        requestIndexId = fixtures.insertRequestIndex(shopId, "THUMBNAIL_CHANGE", imageRequestId, "PENDING");
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("C1 가게 이미지 승인 대역이 미커밋인 사이 점주의 취소가 요청 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 409 SHOP_REQUEST_NOT_CANCELABLE이고, 승인과 바뀐 이미지가 남는다")
    void cancelIsRejectedAfterApproval() throws Exception {
        MockHttpServletResponse response = cancelWhileAdminHoldsRow(true);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"SHOP_REQUEST_NOT_CANCELABLE\"");
        assertThat(requestStatus()).isEqualTo("APPROVED");
        assertThat(indexStatus()).isEqualTo("APPROVED");
        assertThat(thumbnailFileId()).isEqualTo(REQUESTED_IMAGE_FILE_ID);
    }

    @Test
    @DisplayName("C2 대조: 가게 이미지 승인 대역이 롤백하면 잠금 대기 뒤 200이고, 요청이 취소되며 이미지는 그대로다")
    void cancelSucceedsAfterApprovalRollback() throws Exception {
        MockHttpServletResponse response = cancelWhileAdminHoldsRow(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(requestStatus()).isEqualTo("CANCELED");
        assertThat(indexStatus()).isEqualTo("CANCELED");
        assertThat(thumbnailFileId()).isNull();
    }

    private MockHttpServletResponse cancelWhileAdminHoldsRow(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection admin = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            admin.setAutoCommit(false);
            approveRequest(admin);

            pending = executor.submit(this::cancel);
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

    private MockHttpServletResponse cancel() throws Exception {
        return mockMvc.perform(patch(CANCEL_PATH, shopId, requestIndexId)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private void approveRequest(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement(
                 "SELECT id FROM SHOP_IMAGE_CHANGE_REQUEST WHERE id = ? FOR UPDATE");
             PreparedStatement approve = connection.prepareStatement(
                 "UPDATE SHOP_IMAGE_CHANGE_REQUEST SET status = 'APPROVED' WHERE id = ?");
             PreparedStatement applyImage = connection.prepareStatement(
                 "UPDATE SHOP SET thumbnail_image_file_id = ? WHERE id = ?");
             PreparedStatement syncIndex = connection.prepareStatement(
                 "UPDATE SHOP_REQUEST_INDEX SET status = 'APPROVED' WHERE id = ?")) {
            lock.setLong(1, imageRequestId);
            lock.executeQuery().close();
            approve.setLong(1, imageRequestId);
            assertThat(approve.executeUpdate()).isEqualTo(1);
            applyImage.setLong(1, REQUESTED_IMAGE_FILE_ID);
            applyImage.setLong(2, shopId);
            assertThat(applyImage.executeUpdate()).isEqualTo(1);
            syncIndex.setLong(1, requestIndexId);
            assertThat(syncIndex.executeUpdate()).isEqualTo(1);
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

    private String requestStatus() {
        return jdbc.queryForObject(
            "SELECT status FROM SHOP_IMAGE_CHANGE_REQUEST WHERE id = ?", String.class, imageRequestId);
    }

    private String indexStatus() {
        return jdbc.queryForObject("SELECT status FROM SHOP_REQUEST_INDEX WHERE id = ?", String.class, requestIndexId);
    }

    private Long thumbnailFileId() {
        return jdbc.queryForObject("SELECT thumbnail_image_file_id FROM SHOP WHERE id = ?", Long.class, shopId);
    }
}
