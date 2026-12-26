package com.tastyhouse.ceoapi.integration.shop;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class ShopOwnerContentHiddenRaceIntegrationTest extends IntegrationTestSupport {

    private static final String NOTICE_PATH = "/api/shops/v1/{id}/notices/{noticeId}";
    private static final String CONTENT_BOARD_PATH = "/api/shops/v1/{id}/content-boards/{contentBoardId}";
    private static final String ORDER_NOTICE_PATH = "/api/shops/v1/{id}/order-notice";
    private static final String PICKUP_LOCATION_PATH = "/api/shops/v1/{id}/rider-guide/pickup-location";
    private static final String ORIGINAL_NOTICE = "원래 공지";
    private static final String UPDATED_NOTICE = "점주가 고친 공지";
    private static final String ORIGINAL_URL = "https://www.youtube.com/watch?v=a";
    private static final String UPDATED_URL = "https://www.youtube.com/watch?v=b";
    private static final String ORIGINAL_ORDER_NOTICE = "원래 주문안내";
    private static final String UPDATED_ORDER_NOTICE = "점주가 고친 주문안내";
    private static final String HIDDEN_REASON = "개인정보 노출";
    private static final String ORIGINAL_PICKUP_ADDRESS = "서울특별시 강남구 원래로 1";
    private static final String UPDATED_PICKUP_ADDRESS = "서울특별시 강남구 새픽업로 2";
    private static final String ORIGINAL_VISIT_GUIDE = "뒷문으로 오세요";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long noticeId;
    private long contentBoardId;
    private long orderNoticeId;
    private long riderGuideId;
    private String bearer;

    @BeforeEach
    void seedShopContents() {
        long ceoId = fixtures.insertCeo("content-hidden-race-ceo");
        shopId = fixtures.insertShop(ceoId, "관리자 조치 경합 테스트 가게");
        noticeId = fixtures.insertNotice(shopId, ORIGINAL_NOTICE);
        contentBoardId = fixtures.insertContentBoardVideo(shopId, "NEWS", ORIGINAL_URL);
        orderNoticeId = fixtures.insertOrderNotice(shopId, ORIGINAL_ORDER_NOTICE);
        riderGuideId = fixtures.insertRiderGuide(shopId, ORIGINAL_PICKUP_ADDRESS);
        jdbc.update("UPDATE SHOP_RIDER_GUIDE SET visit_guide = ? WHERE id = ?", ORIGINAL_VISIT_GUIDE, riderGuideId);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("H1 게시중단 대역(공지 FOR UPDATE → is_hidden=1)이 미커밋인 사이 점주의 공지 수정이 공지 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 본문은 바뀌되 게시중단이 유지된다")
    void noticeUpdateWaitingOnHideKeepsHidden() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::hideNotice, this::updateNotice, true);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = jdbc.queryForMap("SELECT content, is_hidden FROM SHOP_NOTICE WHERE id = ?", noticeId);
        assertThat(row.get("content")).isEqualTo(UPDATED_NOTICE);
        assertThat(flag(row.get("is_hidden"))).isEqualTo(1);
    }

    @Test
    @DisplayName("H2 대조: 게시중단 대역이 롤백하면 잠금 대기 뒤 공지 수정은 200이고, 본문이 바뀌며 공지는 게시된 채 남는다")
    void noticeUpdateWaitingOnRolledBackHideKeepsVisible() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::hideNotice, this::updateNotice, false);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = jdbc.queryForMap("SELECT content, is_hidden FROM SHOP_NOTICE WHERE id = ?", noticeId);
        assertThat(row.get("content")).isEqualTo(UPDATED_NOTICE);
        assertThat(flag(row.get("is_hidden"))).isZero();
    }

    @Test
    @DisplayName("H3 숨김 대역(콘텐츠보드 FOR UPDATE → is_hidden=1)이 미커밋인 사이 점주의 콘텐츠보드 수정이 글 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 주제·URL은 바뀌되 숨김이 유지된다")
    void contentBoardUpdateWaitingOnHideKeepsHidden() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::hideContentBoard, this::updateContentBoard, true);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = contentBoardRow();
        assertThat(row.get("topic")).isEqualTo("FOOD_STORY");
        assertThat(row.get("youtube_url")).isEqualTo(UPDATED_URL);
        assertThat(flag(row.get("is_hidden"))).isEqualTo(1);
    }

    @Test
    @DisplayName("H4 대조: 숨김 대역이 롤백하면 잠금 대기 뒤 콘텐츠보드 수정은 200이고, 주제·URL이 바뀌며 글은 공개된 채 남는다")
    void contentBoardUpdateWaitingOnRolledBackHideKeepsVisible() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::hideContentBoard, this::updateContentBoard, false);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = contentBoardRow();
        assertThat(row.get("topic")).isEqualTo("FOOD_STORY");
        assertThat(row.get("youtube_url")).isEqualTo(UPDATED_URL);
        assertThat(flag(row.get("is_hidden"))).isZero();
    }

    @Test
    @DisplayName("H5 게시중단 대역(주문안내 FOR UPDATE → is_hidden=1·사유 기록)이 미커밋인 사이 점주의 주문안내 저장이 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 본문은 바뀌되 게시중단과 사유가 유지된다")
    void orderNoticeUpsertWaitingOnHideKeepsHidden() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::hideOrderNotice, this::upsertOrderNotice, true);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = orderNoticeRow();
        assertThat(row.get("content")).isEqualTo(UPDATED_ORDER_NOTICE);
        assertThat(flag(row.get("is_hidden"))).isEqualTo(1);
        assertThat(row.get("hidden_reason")).isEqualTo(HIDDEN_REASON);
    }

    @Test
    @DisplayName("H6 대조: 주문안내 게시중단 대역이 롤백하면 잠금 대기 뒤 주문안내 저장은 200이고, 본문이 바뀌며 게시된 채 사유가 없다")
    void orderNoticeUpsertWaitingOnRolledBackHideKeepsVisible() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::hideOrderNotice, this::upsertOrderNotice, false);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = orderNoticeRow();
        assertThat(row.get("content")).isEqualTo(UPDATED_ORDER_NOTICE);
        assertThat(flag(row.get("is_hidden"))).isZero();
        assertThat(row.get("hidden_reason")).isNull();
    }

    @Test
    @DisplayName("H7 문구 삭제 대역(라이더 안내 FOR UPDATE → visit_guide NULL)이 미커밋인 사이 점주의 픽업 위치 저장이 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 픽업 위치는 바뀌되 방문 안내 문구는 삭제된 채다")
    void pickupLocationUpdateWaitingOnVisitGuideDeleteKeepsDeleted() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::deleteVisitGuide, this::updatePickupLocation, true);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = riderGuideRow();
        assertThat(row.get("pickup_road_address")).isEqualTo(UPDATED_PICKUP_ADDRESS);
        assertThat(row.get("visit_guide")).isNull();
    }

    @Test
    @DisplayName("H8 대조: 문구 삭제 대역이 롤백하면 잠금 대기 뒤 픽업 위치 저장은 200이고, 픽업 위치가 바뀌며 방문 안내 문구가 남는다")
    void pickupLocationUpdateWaitingOnRolledBackVisitGuideDeleteKeepsGuide() throws Exception {
        MockHttpServletResponse response = saveWhileAdminHoldsRow(this::deleteVisitGuide, this::updatePickupLocation, false);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = riderGuideRow();
        assertThat(row.get("pickup_road_address")).isEqualTo(UPDATED_PICKUP_ADDRESS);
        assertThat(row.get("visit_guide")).isEqualTo(ORIGINAL_VISIT_GUIDE);
    }

    private MockHttpServletResponse saveWhileAdminHoldsRow(
        AdminAction adminAction,
        Callable<MockHttpServletResponse> ownerSave,
        boolean commit
    ) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection admin = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            admin.setAutoCommit(false);
            adminAction.apply(admin);

            pending = executor.submit(ownerSave);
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

    private MockHttpServletResponse updateNotice() throws Exception {
        return mockMvc.perform(multipart(HttpMethod.PUT, NOTICE_PATH, shopId, noticeId)
                .param("content", UPDATED_NOTICE)
                .param("keepExistingImages", "true")
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private MockHttpServletResponse updateContentBoard() throws Exception {
        return mockMvc.perform(multipart(HttpMethod.PUT, CONTENT_BOARD_PATH, shopId, contentBoardId)
                .param("topic", "FOOD_STORY")
                .param("youtubeUrl", UPDATED_URL)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
    }

    private MockHttpServletResponse upsertOrderNotice() throws Exception {
        String body = "{\"content\":\"" + UPDATED_ORDER_NOTICE + "\"}";
        return sendJson(ORDER_NOTICE_PATH, body);
    }

    private MockHttpServletResponse updatePickupLocation() throws Exception {
        String body = "{\"roadAddress\":\"" + UPDATED_PICKUP_ADDRESS + "\",\"latitude\":37.51,\"longitude\":127.01}";
        return sendJson(PICKUP_LOCATION_PATH, body);
    }

    private MockHttpServletResponse sendJson(String path, String body) throws Exception {
        return mockMvc.perform(put(path, shopId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void hideNotice(Connection connection) throws SQLException {
        lockAndUpdate(connection, "SHOP_NOTICE", noticeId, "UPDATE SHOP_NOTICE SET is_hidden = 1 WHERE id = ?");
    }

    private void hideContentBoard(Connection connection) throws SQLException {
        lockAndUpdate(connection, "SHOP_CONTENT_BOARD", contentBoardId,
            "UPDATE SHOP_CONTENT_BOARD SET is_hidden = 1 WHERE id = ?");
    }

    private void hideOrderNotice(Connection connection) throws SQLException {
        lockAndUpdate(connection, "SHOP_ORDER_NOTICE", orderNoticeId,
            "UPDATE SHOP_ORDER_NOTICE SET is_hidden = TRUE, hidden_reason = '" + HIDDEN_REASON + "' WHERE id = ?");
    }

    private void deleteVisitGuide(Connection connection) throws SQLException {
        lockAndUpdate(connection, "SHOP_RIDER_GUIDE", riderGuideId,
            "UPDATE SHOP_RIDER_GUIDE SET visit_guide = NULL WHERE id = ?");
    }

    private static void lockAndUpdate(Connection connection, String table, long rowId, String updateSql)
        throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM " + table + " WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement(updateSql)) {
            lock.setLong(1, rowId);
            lock.executeQuery().close();
            update.setLong(1, rowId);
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

    private static int flag(Object value) {
        if (value instanceof Boolean bool) {
            return bool ? 1 : 0;
        }
        return ((Number) value).intValue();
    }

    private Map<String, Object> contentBoardRow() {
        return jdbc.queryForMap(
            "SELECT topic, youtube_url, is_hidden FROM SHOP_CONTENT_BOARD WHERE id = ?", contentBoardId);
    }

    private Map<String, Object> orderNoticeRow() {
        return jdbc.queryForMap(
            "SELECT content, is_hidden, hidden_reason FROM SHOP_ORDER_NOTICE WHERE id = ?", orderNoticeId);
    }

    private Map<String, Object> riderGuideRow() {
        return jdbc.queryForMap(
            "SELECT pickup_road_address, visit_guide FROM SHOP_RIDER_GUIDE WHERE id = ?", riderGuideId);
    }

    @FunctionalInterface
    private interface AdminAction {

        void apply(Connection connection) throws SQLException;
    }
}
