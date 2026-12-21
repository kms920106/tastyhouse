package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopContentBoardAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String CONTENT_BOARDS_PATH = "/api/shops/v1/{id}/content-boards";
    private static final String CONTENT_BOARD_PATH = "/api/shops/v1/{id}/content-boards/{contentBoardId}";
    private static final String ORIGINAL_URL = "https://www.youtube.com/watch?v=a";
    private static final String UPDATED_URL = "https://www.youtube.com/watch?v=b";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long otherShopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("content-board-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("content-board-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "콘텐츠 게시판 인가 통합 테스트 가게 1");
        otherShopId = fixtures.insertShop(otherCeoId, "콘텐츠 게시판 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("B1 다른 점주가 남의 가게에 영상 글을 등록하면 403 SHOP_ACCESS_DENIED이고 글이 0행이며 이력이 없다")
    void otherOwnerCannotCreateContentBoard() throws Exception {
        createVideo(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(contentBoardCount()).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("B2 가게 점주가 영상 글을 등록하면 200이고 1행이 생기며 CONTENT_BOARD CREATE 이력이 1행 남는다")
    void ownerCreatesContentBoard() throws Exception {
        createVideo(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT content_type, topic, youtube_url FROM SHOP_CONTENT_BOARD WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("content_type")).isEqualTo("VIDEO");
        assertThat(rows.get(0).get("topic")).isEqualTo("NEWS");
        assertThat(rows.get(0).get("youtube_url")).isEqualTo(ORIGINAL_URL);
        assertSingleChangeHistory("CONTENT_BOARD", "CREATE");
    }

    @Test
    @DisplayName("B3 다른 점주가 남의 가게 영상 글을 수정하면 403 SHOP_ACCESS_DENIED이고 주제·URL이 그대로이며 이력이 없다")
    void otherOwnerCannotUpdateContentBoard() throws Exception {
        long contentBoardId = fixtures.insertContentBoardVideo(shopId, "NEWS", ORIGINAL_URL);

        updateVideo(contentBoardId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        Map<String, Object> row = contentBoardRow(contentBoardId);
        assertThat(row.get("topic")).isEqualTo("NEWS");
        assertThat(row.get("youtube_url")).isEqualTo(ORIGINAL_URL);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("B4 가게 점주가 영상 글을 수정하면 200이고 주제·URL이 바뀌며 CONTENT_BOARD UPDATE 이력이 1행 남는다")
    void ownerUpdatesContentBoard() throws Exception {
        long contentBoardId = fixtures.insertContentBoardVideo(shopId, "NEWS", ORIGINAL_URL);

        updateVideo(contentBoardId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        Map<String, Object> row = contentBoardRow(contentBoardId);
        assertThat(row.get("topic")).isEqualTo("FOOD_STORY");
        assertThat(row.get("youtube_url")).isEqualTo(UPDATED_URL);
        assertSingleChangeHistory("CONTENT_BOARD", "UPDATE");
    }

    @Test
    @DisplayName("B5 다른 점주가 남의 가게 영상 글을 삭제하면 403 SHOP_ACCESS_DENIED이고 글이 남으며 이력이 없다")
    void otherOwnerCannotDeleteContentBoard() throws Exception {
        long contentBoardId = fixtures.insertContentBoardVideo(shopId, "NEWS", ORIGINAL_URL);

        deleteContentBoard(shopId, contentBoardId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(contentBoardExists(contentBoardId)).isTrue();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("B6 가게 점주가 영상 글을 삭제하면 200이고 글이 사라지며 CONTENT_BOARD DELETE 이력이 1행 남는다")
    void ownerDeletesContentBoard() throws Exception {
        long contentBoardId = fixtures.insertContentBoardVideo(shopId, "NEWS", ORIGINAL_URL);

        deleteContentBoard(shopId, contentBoardId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(contentBoardExists(contentBoardId)).isFalse();
        assertSingleChangeHistory("CONTENT_BOARD", "DELETE");
    }

    @Test
    @DisplayName("B7 가게 점주가 자기 가게 경로로 남의 가게 글을 삭제하면 404 SHOP_CONTENT_BOARD_NOT_FOUND이고 글이 남으며 이력이 없다")
    void ownerCannotDeleteOtherShopContentBoardThroughOwnShopPath() throws Exception {
        long otherContentBoardId = fixtures.insertContentBoardVideo(otherShopId, "NEWS", ORIGINAL_URL);

        deleteContentBoard(shopId, otherContentBoardId, tokens.ceo(ownerCeoId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("SHOP_CONTENT_BOARD_NOT_FOUND"));

        assertThat(contentBoardExists(otherContentBoardId)).isTrue();
        assertNoChangeHistory();
    }

    private ResultActions createVideo(String token) throws Exception {
        return mockMvc.perform(multipart(CONTENT_BOARDS_PATH, shopId)
            .param("contentType", "VIDEO")
            .param("topic", "NEWS")
            .param("youtubeUrl", ORIGINAL_URL)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions updateVideo(long contentBoardId, String token) throws Exception {
        return mockMvc.perform(multipart(HttpMethod.PUT, CONTENT_BOARD_PATH, shopId, contentBoardId)
            .param("topic", "FOOD_STORY")
            .param("youtubeUrl", UPDATED_URL)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions deleteContentBoard(long pathShopId, long contentBoardId, String token) throws Exception {
        return mockMvc.perform(delete(CONTENT_BOARD_PATH, pathShopId, contentBoardId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private int contentBoardCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_CONTENT_BOARD WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
    }

    private boolean contentBoardExists(long contentBoardId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_CONTENT_BOARD WHERE id = ?", Integer.class, contentBoardId);
        return count != null && count > 0;
    }

    private Map<String, Object> contentBoardRow(long contentBoardId) {
        return jdbc.queryForMap("SELECT topic, youtube_url FROM SHOP_CONTENT_BOARD WHERE id = ?", contentBoardId);
    }

    private void assertNoChangeHistory() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, shopId);
        assertThat(count).isZero();
    }

    private void assertSingleChangeHistory(String changeType, String actionType) {
        List<Map<String, Object>> histories = jdbc.queryForList(
            "SELECT change_type, action_type, actor_type, actor_id FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", shopId);
        assertThat(histories).hasSize(1);
        Map<String, Object> history = histories.get(0);
        assertThat(history.get("change_type")).isEqualTo(changeType);
        assertThat(history.get("action_type")).isEqualTo(actionType);
        assertThat(history.get("actor_type")).isEqualTo("CEO");
        assertThat(((Number) history.get("actor_id")).longValue()).isEqualTo(ownerCeoId);
    }
}
