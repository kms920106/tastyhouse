package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopNoticeAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String NOTICES_PATH = "/api/shops/v1/{id}/notices";
    private static final String NOTICE_PATH = "/api/shops/v1/{id}/notices/{noticeId}";
    private static final String NOTICE_EXPOSURE_PATH = "/api/shops/v1/{id}/notices/{noticeId}/exposure";
    private static final String CREATE_CONTENT = "오늘 영업합니다";
    private static final String ORIGINAL_CONTENT = "원래 공지";
    private static final String UPDATED_CONTENT = "수정 공지";
    private static final String EXPOSURE_BODY = "{\"exposed\":true}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long otherShopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("notice-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("notice-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "공지 인가 통합 테스트 가게 1");
        otherShopId = fixtures.insertShop(otherCeoId, "공지 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("N1 다른 점주가 남의 가게에 공지를 등록하면 403 SHOP_ACCESS_DENIED이고 공지가 0행이며 이력이 없다")
    void otherOwnerCannotCreateNotice() throws Exception {
        createNotice(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(noticeCount(shopId)).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("N2 가게 점주가 공지를 등록하면 200이고 새 id가 반환되어 1행이 생기며 NOTICE CREATE 이력이 1행 남는다")
    void ownerCreatesNotice() throws Exception {
        MvcResult result = createNotice(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andReturn();

        long createdId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data")).longValue();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT id, content FROM SHOP_NOTICE WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(((Number) rows.get(0).get("id")).longValue()).isEqualTo(createdId);
        assertThat(rows.get(0).get("content")).isEqualTo(CREATE_CONTENT);
        assertSingleChangeHistory("NOTICE", "CREATE");
    }

    @Test
    @DisplayName("N3 다른 점주가 남의 가게 공지를 수정하면 403 SHOP_ACCESS_DENIED이고 본문이 그대로이며 이력이 없다")
    void otherOwnerCannotUpdateNotice() throws Exception {
        long noticeId = fixtures.insertNotice(shopId, ORIGINAL_CONTENT);

        updateNotice(noticeId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(noticeContent(noticeId)).isEqualTo(ORIGINAL_CONTENT);
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("N4 가게 점주가 공지를 수정하면 200이고 본문이 바뀌며 NOTICE UPDATE 이력이 1행 남는다")
    void ownerUpdatesNotice() throws Exception {
        long noticeId = fixtures.insertNotice(shopId, ORIGINAL_CONTENT);

        updateNotice(noticeId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(noticeContent(noticeId)).isEqualTo(UPDATED_CONTENT);
        assertSingleChangeHistory("NOTICE", "UPDATE");
    }

    @Test
    @DisplayName("N5 다른 점주가 남의 가게 공지를 삭제하면 403 SHOP_ACCESS_DENIED이고 공지가 남으며 이력이 없다")
    void otherOwnerCannotDeleteNotice() throws Exception {
        long noticeId = fixtures.insertNotice(shopId, ORIGINAL_CONTENT);

        deleteNotice(shopId, noticeId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(noticeExists(noticeId)).isTrue();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("N6 가게 점주가 공지를 삭제하면 200이고 공지가 사라지며 NOTICE DELETE 이력이 1행 남는다")
    void ownerDeletesNotice() throws Exception {
        long noticeId = fixtures.insertNotice(shopId, ORIGINAL_CONTENT);

        deleteNotice(shopId, noticeId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(noticeExists(noticeId)).isFalse();
        assertSingleChangeHistory("NOTICE", "DELETE");
    }

    @Test
    @DisplayName("N7 다른 점주가 남의 가게 공지를 노출로 바꾸면 403 SHOP_ACCESS_DENIED이고 is_exposed가 0 그대로이며 이력이 없다")
    void otherOwnerCannotChangeExposure() throws Exception {
        long noticeId = fixtures.insertNotice(shopId, ORIGINAL_CONTENT);

        changeExposure(noticeId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(noticeExposed(noticeId)).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("N8 가게 점주가 공지를 노출로 바꾸면 200이고 is_exposed가 1이 되며 NOTICE UPDATE 이력이 1행 남는다")
    void ownerChangesExposure() throws Exception {
        long noticeId = fixtures.insertNotice(shopId, ORIGINAL_CONTENT);

        changeExposure(noticeId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(noticeExposed(noticeId)).isEqualTo(1);
        assertSingleChangeHistory("NOTICE", "UPDATE");
    }

    @Test
    @DisplayName("N9 가게 점주가 자기 가게 경로로 남의 가게 공지를 삭제하면 404 SHOP_NOTICE_NOT_FOUND이고 공지가 남으며 이력이 없다")
    void ownerCannotDeleteOtherShopNoticeThroughOwnShopPath() throws Exception {
        long otherNoticeId = fixtures.insertNotice(otherShopId, ORIGINAL_CONTENT);

        deleteNotice(shopId, otherNoticeId, tokens.ceo(ownerCeoId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("SHOP_NOTICE_NOT_FOUND"));

        assertThat(noticeExists(otherNoticeId)).isTrue();
        assertNoChangeHistory();
    }

    private ResultActions createNotice(String token) throws Exception {
        return mockMvc.perform(multipart(NOTICES_PATH, shopId)
            .param("content", CREATE_CONTENT)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions updateNotice(long noticeId, String token) throws Exception {
        return mockMvc.perform(multipart(HttpMethod.PUT, NOTICE_PATH, shopId, noticeId)
            .param("content", UPDATED_CONTENT)
            .param("keepExistingImages", "true")
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions deleteNotice(long pathShopId, long noticeId, String token) throws Exception {
        return mockMvc.perform(delete(NOTICE_PATH, pathShopId, noticeId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions changeExposure(long noticeId, String token) throws Exception {
        return mockMvc.perform(put(NOTICE_EXPOSURE_PATH, shopId, noticeId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(EXPOSURE_BODY));
    }

    private int noticeCount(long targetShopId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_NOTICE WHERE shop_id = ?", Integer.class, targetShopId);
        return count == null ? 0 : count;
    }

    private boolean noticeExists(long noticeId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_NOTICE WHERE id = ?", Integer.class, noticeId);
        return count != null && count > 0;
    }

    private String noticeContent(long noticeId) {
        return jdbc.queryForObject("SELECT content FROM SHOP_NOTICE WHERE id = ?", String.class, noticeId);
    }

    private int noticeExposed(long noticeId) {
        Integer value = jdbc.queryForObject("SELECT is_exposed FROM SHOP_NOTICE WHERE id = ?", Integer.class, noticeId);
        return value == null ? 0 : value;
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
