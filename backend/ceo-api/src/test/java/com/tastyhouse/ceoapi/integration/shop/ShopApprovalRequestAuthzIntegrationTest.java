package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.TestImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopApprovalRequestAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String TRADEMARK_REQUEST_PATH = "/api/shops/v1/{id}/trademark/requests";
    private static final String THUMBNAIL_REQUEST_PATH = "/api/shops/v1/{id}/thumbnail/requests";
    private static final String DELIVERY_AREA_ADJUSTMENT_PATH = "/api/shops/v1/{id}/delivery-area-adjustments";
    private static final String REQUEST_CANCEL_PATH = "/api/shops/v1/{id}/requests/{requestId}/cancel";
    private static final String REQUEST_COMMENTS_PATH = "/api/shops/v1/{id}/requests/{requestId}/comments";
    private static final String STORED_FILE_PATH = "integration/2026/12/21/test.png";
    private static final String COMMENT_BODY = "{\"content\":\"확인 부탁드립니다\"}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long otherShopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("approval-request-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("approval-request-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "심사 요청 인가 통합 테스트 가게 1");
        otherShopId = fixtures.insertShop(otherCeoId, "심사 요청 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("W1 다른 점주가 남의 가게 상표 변경을 요청하면 403 SHOP_ACCESS_DENIED이고 요청·색인이 0행이며 저장소 호출과 이력이 없다")
    void otherOwnerCannotRequestTrademarkChange() throws Exception {
        requestTrademark(shopId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowCount("SHOP_IMAGE_CHANGE_REQUEST", shopId)).isZero();
        assertThat(rowCount("SHOP_REQUEST_INDEX", shopId)).isZero();
        assertThat(uploadedFileCount()).isZero();
        verify(fileStoragePort, never()).store(any(), anyString(), anyString(), anyString());
        assertNoChangeHistory(shopId);
    }

    @Test
    @DisplayName("W2 가게 점주가 상표 변경을 요청하면 200이고 TRADEMARK PENDING 요청·TRADEMARK_CHANGE 색인이 1행씩 생기며 TRADEMARK_CHANGE_REQUEST CREATE 이력이 1행 남는다")
    void ownerRequestsTrademarkChange() throws Exception {
        stubFileStorage();

        requestTrademark(shopId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertSingleImageChangeRequest("TRADEMARK");
        assertSingleRequestIndex("TRADEMARK_CHANGE");
        assertSingleChangeHistory("TRADEMARK_CHANGE_REQUEST", "CREATE");
    }

    @Test
    @DisplayName("W3 다른 점주가 남의 가게 썸네일 변경을 요청하면 403 SHOP_ACCESS_DENIED이고 요청·색인이 0행이며 저장소 호출과 이력이 없다")
    void otherOwnerCannotRequestThumbnailChange() throws Exception {
        requestThumbnail(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowCount("SHOP_IMAGE_CHANGE_REQUEST", shopId)).isZero();
        assertThat(rowCount("SHOP_REQUEST_INDEX", shopId)).isZero();
        assertThat(uploadedFileCount()).isZero();
        verify(fileStoragePort, never()).store(any(), anyString(), anyString(), anyString());
        assertNoChangeHistory(shopId);
    }

    @Test
    @DisplayName("W4 가게 점주가 썸네일 변경을 요청하면 200이고 THUMBNAIL PENDING 요청·THUMBNAIL_CHANGE 색인이 1행씩 생기며 THUMBNAIL_CHANGE_REQUEST CREATE 이력이 1행 남는다")
    void ownerRequestsThumbnailChange() throws Exception {
        stubFileStorage();

        requestThumbnail(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertSingleImageChangeRequest("THUMBNAIL");
        assertSingleRequestIndex("THUMBNAIL_CHANGE");
        assertSingleChangeHistory("THUMBNAIL_CHANGE_REQUEST", "CREATE");
    }

    @Test
    @DisplayName("W5 다른 점주가 남의 가게 배달지역 조정을 신청하면 403 SHOP_ACCESS_DENIED이고 신청·색인이 0행이며 저장소 호출과 이력이 없다")
    void otherOwnerCannotRequestDeliveryAreaAdjustment() throws Exception {
        requestDeliveryAreaAdjustment(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowCount("SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST", shopId)).isZero();
        assertThat(rowCount("SHOP_REQUEST_INDEX", shopId)).isZero();
        assertThat(uploadedFileCount()).isZero();
        verify(fileStoragePort, never()).store(any(), anyString(), anyString(), anyString());
        assertNoChangeHistory(shopId);
    }

    @Test
    @DisplayName("W6 가게 점주가 배달지역 조정을 신청하면 200이고 PENDING 신청·DELIVERY_AREA_ADJUSTMENT 색인이 1행씩 생기며 DELIVERY_AREA_ADJUSTMENT CREATE 이력이 1행 남는다")
    void ownerRequestsDeliveryAreaAdjustment() throws Exception {
        stubFileStorage();

        requestDeliveryAreaAdjustment(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<String> statuses = jdbc.queryForList(
            "SELECT status FROM SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST WHERE shop_id = ?", String.class, shopId);
        assertThat(statuses).containsExactly("PENDING");
        assertSingleRequestIndex("DELIVERY_AREA_ADJUSTMENT");
        assertSingleChangeHistory("DELIVERY_AREA_ADJUSTMENT", "CREATE");
    }

    @Test
    @DisplayName("W7 다른 점주가 남의 가게 썸네일 요청을 취소하면 403 SHOP_ACCESS_DENIED이고 원본 요청·색인이 PENDING 그대로다")
    void otherOwnerCannotCancelRequest() throws Exception {
        long sourceRequestId = fixtures.insertImageChangeRequest(shopId, "THUMBNAIL", "PENDING");
        long requestIndexId = fixtures.insertRequestIndex(shopId, "THUMBNAIL_CHANGE", sourceRequestId, "PENDING");

        cancel(shopId, requestIndexId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(statusOf("SHOP_IMAGE_CHANGE_REQUEST", sourceRequestId)).isEqualTo("PENDING");
        assertThat(statusOf("SHOP_REQUEST_INDEX", requestIndexId)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("W8 가게 점주가 썸네일 요청을 취소하면 200이고 원본 요청·색인이 CANCELED가 된다")
    void ownerCancelsRequest() throws Exception {
        long sourceRequestId = fixtures.insertImageChangeRequest(shopId, "THUMBNAIL", "PENDING");
        long requestIndexId = fixtures.insertRequestIndex(shopId, "THUMBNAIL_CHANGE", sourceRequestId, "PENDING");

        cancel(shopId, requestIndexId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(statusOf("SHOP_IMAGE_CHANGE_REQUEST", sourceRequestId)).isEqualTo("CANCELED");
        assertThat(statusOf("SHOP_REQUEST_INDEX", requestIndexId)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("W9 다른 점주가 남의 가게 요청에 댓글을 달면 403 SHOP_ACCESS_DENIED이고 댓글이 0행이다")
    void otherOwnerCannotCommentOnRequest() throws Exception {
        long sourceRequestId = fixtures.insertImageChangeRequest(shopId, "THUMBNAIL", "PENDING");
        long requestIndexId = fixtures.insertRequestIndex(shopId, "THUMBNAIL_CHANGE", sourceRequestId, "PENDING");

        comment(shopId, requestIndexId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(commentCount(requestIndexId)).isZero();
    }

    @Test
    @DisplayName("W10 가게 점주가 자기 가게 요청에 댓글을 달면 200이고 새 댓글 id가 반환되어 1행이 생긴다")
    void ownerCommentsOnRequest() throws Exception {
        long sourceRequestId = fixtures.insertImageChangeRequest(shopId, "THUMBNAIL", "PENDING");
        long requestIndexId = fixtures.insertRequestIndex(shopId, "THUMBNAIL_CHANGE", sourceRequestId, "PENDING");

        MvcResult result = comment(shopId, requestIndexId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andReturn();

        long commentId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data")).longValue();
        List<Map<String, Object>> comments = jdbc.queryForList(
            "SELECT id, author_type, author_id FROM SHOP_REQUEST_COMMENT WHERE shop_request_index_id = ?", requestIndexId);
        assertThat(comments).hasSize(1);
        assertThat(((Number) comments.get(0).get("id")).longValue()).isEqualTo(commentId);
        assertThat(comments.get(0).get("author_type")).isEqualTo("CEO");
        assertThat(((Number) comments.get(0).get("author_id")).longValue()).isEqualTo(ownerCeoId);
    }

    @Test
    @DisplayName("W11 가게 점주가 자기 가게 경로로 남의 가게 요청을 취소하면 404 SHOP_REQUEST_NOT_FOUND이고 원본 요청·색인이 PENDING 그대로다")
    void ownerCannotCancelOtherShopRequestThroughOwnShopPath() throws Exception {
        long otherSourceRequestId = fixtures.insertImageChangeRequest(otherShopId, "THUMBNAIL", "PENDING");
        long otherRequestIndexId = fixtures.insertRequestIndex(otherShopId, "THUMBNAIL_CHANGE", otherSourceRequestId, "PENDING");

        cancel(shopId, otherRequestIndexId, tokens.ceo(ownerCeoId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("SHOP_REQUEST_NOT_FOUND"));

        assertThat(statusOf("SHOP_IMAGE_CHANGE_REQUEST", otherSourceRequestId)).isEqualTo("PENDING");
        assertThat(statusOf("SHOP_REQUEST_INDEX", otherRequestIndexId)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("W12 가게 점주가 자기 가게 경로로 남의 가게 요청에 댓글을 달면 404 SHOP_REQUEST_NOT_FOUND이고 댓글이 0행이다")
    void ownerCannotCommentOnOtherShopRequestThroughOwnShopPath() throws Exception {
        long otherSourceRequestId = fixtures.insertImageChangeRequest(otherShopId, "THUMBNAIL", "PENDING");
        long otherRequestIndexId = fixtures.insertRequestIndex(otherShopId, "THUMBNAIL_CHANGE", otherSourceRequestId, "PENDING");

        comment(shopId, otherRequestIndexId, tokens.ceo(ownerCeoId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("SHOP_REQUEST_NOT_FOUND"));

        assertThat(commentCount(otherRequestIndexId)).isZero();
    }

    @Test
    @DisplayName("W13 가게 점주가 남의 가게 경로로 상표 변경을 요청하면 403 SHOP_ACCESS_DENIED이고 남의 가게 요청이 0행이다")
    void ownerCannotRequestTrademarkChangeForOtherShop() throws Exception {
        requestTrademark(otherShopId, tokens.ceo(ownerCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(rowCount("SHOP_IMAGE_CHANGE_REQUEST", otherShopId)).isZero();
        assertThat(rowCount("SHOP_REQUEST_INDEX", otherShopId)).isZero();
        verify(fileStoragePort, never()).store(any(), anyString(), anyString(), anyString());
        assertNoChangeHistory(otherShopId);
    }

    private void stubFileStorage() {
        given(fileStoragePort.store(any(), anyString(), anyString(), anyString())).willReturn(STORED_FILE_PATH);
    }

    private ResultActions requestTrademark(long pathShopId, String token) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
            "file", "logo.jpg", MediaType.IMAGE_JPEG_VALUE, TestImages.jpeg(560, 560));
        return mockMvc.perform(multipart(TRADEMARK_REQUEST_PATH, pathShopId)
            .file(file)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions requestThumbnail(String token) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
            "file", "thumbnail.png", MediaType.IMAGE_PNG_VALUE, TestImages.png(700, 700));
        return mockMvc.perform(multipart(THUMBNAIL_REQUEST_PATH, shopId)
            .file(file)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions requestDeliveryAreaAdjustment(String token) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
            "file", "agreement.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.4 integration".getBytes());
        return mockMvc.perform(multipart(DELIVERY_AREA_ADJUSTMENT_PATH, shopId)
            .file(file)
            .param("counterpartShopName", "옆집")
            .param("counterpartBusinessNumber", "1234567890")
            .param("franchiseName", "브랜드")
            .param("reason", "배달 구역 겹침 조정")
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions cancel(long pathShopId, long requestIndexId, String token) throws Exception {
        return mockMvc.perform(patch(REQUEST_CANCEL_PATH, pathShopId, requestIndexId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions comment(long pathShopId, long requestIndexId, String token) throws Exception {
        return mockMvc.perform(post(REQUEST_COMMENTS_PATH, pathShopId, requestIndexId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(COMMENT_BODY));
    }

    private int rowCount(String table, long targetShopId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM " + table + " WHERE shop_id = ?", Integer.class, targetShopId);
        return count == null ? 0 : count;
    }

    private String statusOf(String table, long id) {
        return jdbc.queryForObject("SELECT status FROM " + table + " WHERE id = ?", String.class, id);
    }

    private int commentCount(long requestIndexId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_REQUEST_COMMENT WHERE shop_request_index_id = ?", Integer.class, requestIndexId);
        return count == null ? 0 : count;
    }

    private int uploadedFileCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM UPLOADED_FILE", Integer.class);
        return count == null ? 0 : count;
    }

    private void assertSingleImageChangeRequest(String imageType) {
        List<Map<String, Object>> requests = jdbc.queryForList(
            "SELECT image_type, status FROM SHOP_IMAGE_CHANGE_REQUEST WHERE shop_id = ?", shopId);
        assertThat(requests).hasSize(1);
        assertThat(requests.get(0).get("image_type")).isEqualTo(imageType);
        assertThat(requests.get(0).get("status")).isEqualTo("PENDING");
    }

    private void assertSingleRequestIndex(String requestType) {
        List<String> requestTypes = jdbc.queryForList(
            "SELECT request_type FROM SHOP_REQUEST_INDEX WHERE shop_id = ?", String.class, shopId);
        assertThat(requestTypes).containsExactly(requestType);
    }

    private void assertNoChangeHistory(long targetShopId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, targetShopId);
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
