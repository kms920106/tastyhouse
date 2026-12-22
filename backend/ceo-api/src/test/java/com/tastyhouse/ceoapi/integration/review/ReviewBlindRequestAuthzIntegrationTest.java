package com.tastyhouse.ceoapi.integration.review;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReviewBlindRequestAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String CREATE_PATH = "/api/shops/v1/{id}/reviews/{reviewId}/blind-requests";
    private static final String CANCEL_PATH = "/api/shops/v1/{id}/reviews/blind-requests/{requestId}/cancel";
    private static final String REQUEST_BODY = """
        {"reason":"PROFANITY","detailReason":"욕설이 포함되어 있습니다"}""";
    private static final int PRODUCT_PRICE = 10_000;

    private long ceoAId;
    private long ceoBId;
    private long shopAId;
    private long shopBId;
    private long shopAReviewId;
    private long shopBReviewId;
    private long shopARequestId;

    @BeforeEach
    void seedBlindRequests() {
        ceoAId = fixtures.insertCeo("blind-authz-ceo-a");
        ceoBId = fixtures.insertCeo("blind-authz-ceo-b");
        long memberId = fixtures.insertMember("blind-authz-member");
        shopAId = fixtures.insertShop(ceoAId, "게시중단 인가 통합 테스트 가게 A");
        shopBId = fixtures.insertShop(ceoBId, "게시중단 인가 통합 테스트 가게 B");
        long shopAProductId = fixtures.insertProduct(shopAId, "가게 A 메뉴", PRODUCT_PRICE);
        long shopBProductId = fixtures.insertProduct(shopBId, "가게 B 메뉴", PRODUCT_PRICE);
        shopAReviewId = fixtures.insertReview(memberId, shopAId, shopAProductId, "가게 A 리뷰");
        shopBReviewId = fixtures.insertReview(memberId, shopBId, shopBProductId, "가게 B 리뷰");
        long shopAPendingReviewId = fixtures.insertReview(memberId, shopAId, shopAProductId, "가게 A 요청 대상 리뷰");
        shopARequestId = fixtures.insertPendingReviewBlindRequest(shopAPendingReviewId, shopAId, ceoAId);
        fixtures.insertRequestIndex(shopAId, "REVIEW_BLIND", shopARequestId, "PENDING");
    }

    @Test
    @DisplayName("Z1 점주 B가 가게 A 경로로 게시중단을 요청하면 403 SHOP_ACCESS_DENIED이고 요청 행 수는 그대로다")
    void otherOwnerCannotRequestOnForeignShopPath() throws Exception {
        perform(createRequest(shopAId, shopAReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(requestCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Z2 점주 B가 가게 B 경로에 가게 A의 리뷰 id로 게시중단을 요청하면 403 SHOP_ACCESS_DENIED이고 요청 행 수는 그대로다")
    void ownShopPathWithForeignReviewIsDeniedOnRequest() throws Exception {
        perform(createRequest(shopBId, shopAReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(requestCount()).isEqualTo(1);
        assertThat(requestCountOf(shopAReviewId)).isZero();
    }

    @Test
    @DisplayName("Z3 점주 B가 가게 B 경로에 가게 B 리뷰로 게시중단을 요청하면 200이고 1행이 늘어난다(Z1·Z2의 허용 대조)")
    void ownerRequestsBlindOnOwnReview() throws Exception {
        perform(createRequest(shopBId, shopBReviewId), ceoBId)
            .andExpect(status().isOk());

        assertThat(requestCount()).isEqualTo(2);
        assertThat(requestCountOf(shopBReviewId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Z4 점주 B가 가게 A 경로로 가게 A 요청을 취소하면 403 SHOP_ACCESS_DENIED이고 요청은 PENDING 그대로다")
    void otherOwnerCannotCancelOnForeignShopPath() throws Exception {
        perform(patch(CANCEL_PATH, shopAId, shopARequestId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(requestStatus()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("Z5 점주 B가 가게 B 경로에 가게 A 요청 id로 취소하면 존재를 숨기는 404 REVIEW_BLIND_REQUEST_NOT_FOUND이고 요청은 PENDING 그대로다")
    void ownShopPathWithForeignRequestIsHiddenAsNotFound() throws Exception {
        perform(patch(CANCEL_PATH, shopBId, shopARequestId), ceoBId)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("REVIEW_BLIND_REQUEST_NOT_FOUND"));

        assertThat(requestStatus()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("Z6 점주 A가 가게 A 경로로 자기 요청을 취소하면 200이고 CANCELED가 된다(Z4·Z5의 허용 대조)")
    void ownerCancelsOwnRequest() throws Exception {
        perform(patch(CANCEL_PATH, shopAId, shopARequestId), ceoAId)
            .andExpect(status().isOk());

        assertThat(requestStatus()).isEqualTo("CANCELED");
    }

    private MockHttpServletRequestBuilder createRequest(long shopId, long reviewId) {
        return post(CREATE_PATH, shopId, reviewId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(REQUEST_BODY);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, long ceoId) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(ceoId))));
    }

    private int requestCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM REVIEW_BLIND_REQUEST", Integer.class);
    }

    private int requestCountOf(long reviewId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM REVIEW_BLIND_REQUEST WHERE review_id = ?", Integer.class, reviewId);
    }

    private String requestStatus() {
        return jdbc.queryForObject("SELECT status FROM REVIEW_BLIND_REQUEST WHERE id = ?", String.class, shopARequestId);
    }
}
