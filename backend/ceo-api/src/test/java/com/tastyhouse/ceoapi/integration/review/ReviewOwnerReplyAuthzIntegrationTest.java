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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReviewOwnerReplyAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String OWNER_REPLY_PATH = "/api/shops/v1/{id}/reviews/{reviewId}/owner-reply";
    private static final String ORIGINAL_REPLY = "가게 A 사장님의 원래 답변";
    private static final String NEW_REPLY = "소중한 리뷰 감사합니다";
    private static final int PRODUCT_PRICE = 10_000;

    private long ceoAId;
    private long ceoBId;
    private long shopAId;
    private long shopBId;
    private long shopAReviewId;
    private long shopBReviewId;
    private long shopAReplyId;
    private long shopAUnrepliedReviewId;

    @BeforeEach
    void seedReviews() {
        ceoAId = fixtures.insertCeo("reply-authz-ceo-a");
        ceoBId = fixtures.insertCeo("reply-authz-ceo-b");
        long memberId = fixtures.insertMember("reply-authz-member");
        shopAId = fixtures.insertShop(ceoAId, "답변 인가 통합 테스트 가게 A");
        shopBId = fixtures.insertShop(ceoBId, "답변 인가 통합 테스트 가게 B");
        long shopAProductId = fixtures.insertProduct(shopAId, "가게 A 메뉴", PRODUCT_PRICE);
        long shopBProductId = fixtures.insertProduct(shopBId, "가게 B 메뉴", PRODUCT_PRICE);
        shopAReviewId = fixtures.insertReview(memberId, shopAId, shopAProductId, "가게 A 리뷰");
        shopBReviewId = fixtures.insertReview(memberId, shopBId, shopBProductId, "가게 B 리뷰");
        shopAReplyId = fixtures.insertReviewOwnerReply(shopAReviewId, shopAId, ceoAId, ORIGINAL_REPLY);
        shopAUnrepliedReviewId = fixtures.insertReview(memberId, shopAId, shopAProductId, "가게 A 답변 없는 리뷰");
    }

    @Test
    @DisplayName("Y1 점주 B가 가게 A 경로에 가게 A의 답변 없는 리뷰로 답변을 등록하면 403 SHOP_ACCESS_DENIED이고 답변이 생기지 않는다")
    void otherOwnerCannotRegisterOnForeignShopPath() throws Exception {
        perform(registerReply(shopAId, shopAUnrepliedReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(replyCountOf(shopAUnrepliedReviewId)).isZero();
        assertThat(totalReplyCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Y2 점주 B가 가게 B 경로에 가게 A의 답변 없는 리뷰 id로 답변을 등록하면 403 SHOP_ACCESS_DENIED이고 답변 행 수는 그대로다")
    void ownShopPathWithForeignReviewIsDeniedOnRegister() throws Exception {
        perform(registerReply(shopBId, shopAUnrepliedReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(replyCountOf(shopAUnrepliedReviewId)).isZero();
        assertThat(totalReplyCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("Y3 점주 B가 가게 B 경로에 가게 B 리뷰로 답변을 등록하면 200이고 1행이 생긴다(Y1·Y2의 허용 대조)")
    void ownerRegistersReplyOnOwnReview() throws Exception {
        perform(registerReply(shopBId, shopBReviewId), ceoBId)
            .andExpect(status().isOk());

        assertThat(replyCountOf(shopBReviewId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Y4 점주 B가 가게 B 경로에 가게 A 리뷰 id로 답변을 수정하면 403 SHOP_ACCESS_DENIED이고 가게 A 답변 내용은 그대로다")
    void ownShopPathWithForeignReviewIsDeniedOnModify() throws Exception {
        perform(modifyReply(shopBId, shopAReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(replyContent()).isEqualTo(ORIGINAL_REPLY);
    }

    @Test
    @DisplayName("Y5 점주 A가 자기 가게 답변을 수정하면 200이고 내용이 바뀐다(Y4의 허용 대조)")
    void ownerModifiesOwnReply() throws Exception {
        perform(modifyReply(shopAId, shopAReviewId), ceoAId)
            .andExpect(status().isOk());

        assertThat(replyContent()).isEqualTo(NEW_REPLY);
    }

    @Test
    @DisplayName("Y6 점주 B가 가게 B 경로에 가게 A 리뷰 id로 답변을 삭제하면 403 SHOP_ACCESS_DENIED이고 가게 A 답변이 남는다")
    void ownShopPathWithForeignReviewIsDeniedOnRemove() throws Exception {
        perform(delete(OWNER_REPLY_PATH, shopBId, shopAReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(replyCountOf(shopAReviewId)).isEqualTo(1);
    }

    @Test
    @DisplayName("Y7 점주 A가 자기 가게 답변을 삭제하면 200이고 행이 지워진다(Y6의 허용 대조)")
    void ownerRemovesOwnReply() throws Exception {
        perform(delete(OWNER_REPLY_PATH, shopAId, shopAReviewId), ceoAId)
            .andExpect(status().isOk());

        assertThat(replyCountOf(shopAReviewId)).isZero();
    }

    @Test
    @DisplayName("Y8 점주 B가 가게 A 경로에 가게 A 리뷰로 답변을 수정하면 403 SHOP_ACCESS_DENIED이고 답변 내용은 그대로다(Y5가 허용 대조)")
    void otherOwnerCannotModifyOnForeignShopPath() throws Exception {
        perform(modifyReply(shopAId, shopAReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(replyContent()).isEqualTo(ORIGINAL_REPLY);
    }

    @Test
    @DisplayName("Y9 점주 B가 가게 A 경로에 가게 A 리뷰로 답변을 삭제하면 403 SHOP_ACCESS_DENIED이고 답변이 남는다(Y7이 허용 대조)")
    void otherOwnerCannotRemoveOnForeignShopPath() throws Exception {
        perform(delete(OWNER_REPLY_PATH, shopAId, shopAReviewId), ceoBId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(replyCountOf(shopAReviewId)).isEqualTo(1);
    }

    private MockHttpServletRequestBuilder registerReply(long shopId, long reviewId) {
        return post(OWNER_REPLY_PATH, shopId, reviewId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(replyBody());
    }

    private MockHttpServletRequestBuilder modifyReply(long shopId, long reviewId) {
        return put(OWNER_REPLY_PATH, shopId, reviewId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(replyBody());
    }

    private String replyBody() {
        return """
            {"content":"%s"}""".formatted(NEW_REPLY);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, long ceoId) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(ceoId))));
    }

    private int replyCountOf(long reviewId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM REVIEW_OWNER_REPLY WHERE review_id = ?", Integer.class, reviewId);
    }

    private int totalReplyCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM REVIEW_OWNER_REPLY", Integer.class);
    }

    private String replyContent() {
        return jdbc.queryForObject("SELECT content FROM REVIEW_OWNER_REPLY WHERE id = ?", String.class, shopAReplyId);
    }
}
