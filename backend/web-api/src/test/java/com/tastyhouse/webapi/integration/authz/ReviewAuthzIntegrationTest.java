package com.tastyhouse.webapi.integration.authz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReviewAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String REVIEW_PATH = "/api/reviews/v1/{id}";
    private static final String MENU_REVIEW_PATH = "/api/menu-reviews/v1/{id}";
    private static final String BLIND_CONSENT_PATH = "/api/reviews/v1/{reviewId}/blind/consent";
    private static final String BLIND_REJECT_PATH = "/api/reviews/v1/{reviewId}/blind/reject";
    private static final String WRITE_INFO_PATH = "/api/reviews/v1/write/order-items/{orderProductId}";
    private static final String ORIGINAL_CONTENT = "작성자의 원래 리뷰";
    private static final String UPDATED_CONTENT = "작성자가 고친 리뷰";
    private static final int ORIGINAL_RATING = 3;
    private static final int UPDATED_RATING = 5;
    private static final int PRODUCT_PRICE = 10_000;
    private static final long BLIND_REQUEST_CEO_ID = 1L;

    private long authorId;
    private long otherMemberId;
    private long reviewId;
    private long menuReviewId;
    private long blindedReviewId;
    private long blindRequestId;
    private long orderProductId;

    @BeforeEach
    void seedAuthorResources() {
        authorId = fixtures.insertMember("review-authz-author");
        otherMemberId = fixtures.insertMember("review-authz-other");
        long stationId = fixtures.insertStation("리뷰 인가 테스트역");
        long shopId = fixtures.insertShop("리뷰 인가 통합 테스트 가게", stationId);
        long productId = fixtures.insertProduct(shopId, "리뷰 인가 테스트 상품", PRODUCT_PRICE);
        fixtures.insertProductPrice(productId, PRODUCT_PRICE);
        long orderId = fixtures.insertOrder(authorId, shopId, "REVIEW-AUTHZ-ORDER", "COMPLETED", PRODUCT_PRICE);
        orderProductId = fixtures.insertOrderProduct(orderId, productId, "리뷰 인가 테스트 상품", PRODUCT_PRICE);

        reviewId = fixtures.insertReview(authorId, shopId, productId, ORIGINAL_CONTENT, ORIGINAL_RATING);
        menuReviewId = fixtures.insertMenuReview(authorId, shopId, productId, orderId, orderProductId, ORIGINAL_RATING);
        blindedReviewId = fixtures.insertReview(authorId, shopId, productId, "게시중단된 리뷰", ORIGINAL_RATING);
        blindRequestId = fixtures.insertApprovedReviewBlindRequest(blindedReviewId, shopId, BLIND_REQUEST_CEO_ID);
    }

    @Test
    @DisplayName("V1 다른 회원이 남의 리뷰를 수정하면 403 REVIEW_ACCESS_DENIED이고 리뷰 내용·평점은 그대로다")
    void otherMemberCannotUpdateReview() throws Exception {
        perform(updateReview(), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("REVIEW_ACCESS_DENIED"));

        assertThat(reviewContent()).isEqualTo(ORIGINAL_CONTENT);
        assertThat(reviewTasteRating()).isEqualTo(ORIGINAL_RATING);
    }

    @Test
    @DisplayName("V2 작성자가 같은 수정 요청을 보내면 200이고 내용·평점이 반영된다")
    void authorUpdatesReview() throws Exception {
        perform(updateReview(), authorId)
            .andExpect(status().isOk());

        assertThat(reviewContent()).isEqualTo(UPDATED_CONTENT);
        assertThat(reviewTasteRating()).isEqualTo(UPDATED_RATING);
    }

    @Test
    @DisplayName("V3 다른 회원이 남의 리뷰를 삭제하면 403 REVIEW_ACCESS_DENIED이고 리뷰 행이 남는다")
    void otherMemberCannotDeleteReview() throws Exception {
        perform(delete(REVIEW_PATH, reviewId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("REVIEW_ACCESS_DENIED"));

        assertThat(reviewCount(reviewId)).isEqualTo(1);
    }

    @Test
    @DisplayName("V4 작성자가 자기 리뷰를 삭제하면 200이고 리뷰 행이 지워진다")
    void authorDeletesReview() throws Exception {
        perform(delete(REVIEW_PATH, reviewId), authorId)
            .andExpect(status().isOk());

        assertThat(reviewCount(reviewId)).isZero();
    }

    @Test
    @DisplayName("V5 다른 회원이 남의 메뉴 리뷰를 수정하면 403 MENU_REVIEW_ACCESS_DENIED이고 평점은 그대로다")
    void otherMemberCannotUpdateMenuReview() throws Exception {
        perform(updateMenuReview(), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("MENU_REVIEW_ACCESS_DENIED"));

        assertThat(menuReviewRating()).isEqualTo(ORIGINAL_RATING);
    }

    @Test
    @DisplayName("V6 작성자가 같은 메뉴 리뷰 수정 요청을 보내면 200이고 평점이 반영된다")
    void authorUpdatesMenuReview() throws Exception {
        perform(updateMenuReview(), authorId)
            .andExpect(status().isOk());

        assertThat(menuReviewRating()).isEqualTo(UPDATED_RATING);
    }

    @Test
    @DisplayName("V7 다른 회원이 남의 메뉴 리뷰를 삭제하면 403 MENU_REVIEW_ACCESS_DENIED이고 행이 남는다")
    void otherMemberCannotDeleteMenuReview() throws Exception {
        perform(delete(MENU_REVIEW_PATH, menuReviewId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("MENU_REVIEW_ACCESS_DENIED"));

        assertThat(menuReviewCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("V8 작성자가 자기 메뉴 리뷰를 삭제하면 200이고 행이 지워진다")
    void authorDeletesMenuReview() throws Exception {
        perform(delete(MENU_REVIEW_PATH, menuReviewId), authorId)
            .andExpect(status().isOk());

        assertThat(menuReviewCount()).isZero();
    }

    @Test
    @DisplayName("V9 다른 회원이 게시중단된 남의 리뷰에 삭제 동의하면 존재를 숨기는 404 REVIEW_NOT_FOUND이고 리뷰·요청 상태는 그대로다")
    void otherMemberCannotConsentToDelete() throws Exception {
        perform(post(BLIND_CONSENT_PATH, blindedReviewId), otherMemberId)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("REVIEW_NOT_FOUND"));

        assertThat(reviewCount(blindedReviewId)).isEqualTo(1);
        assertThat(blindRequestStatus()).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("V10 작성자가 게시중단된 자기 리뷰에 삭제 동의하면 200이고 리뷰가 지워지며 요청은 DELETED가 된다")
    void authorConsentsToDelete() throws Exception {
        perform(post(BLIND_CONSENT_PATH, blindedReviewId), authorId)
            .andExpect(status().isOk());

        assertThat(reviewCount(blindedReviewId)).isZero();
        assertThat(blindRequestStatus()).isEqualTo("DELETED");
    }

    @Test
    @DisplayName("V11 다른 회원이 게시중단된 남의 리뷰에 삭제 거부하면 존재를 숨기는 404 REVIEW_NOT_FOUND다")
    void otherMemberCannotRejectDeletion() throws Exception {
        perform(post(BLIND_REJECT_PATH, blindedReviewId), otherMemberId)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("REVIEW_NOT_FOUND"));

        assertThat(reviewCount(blindedReviewId)).isEqualTo(1);
        assertThat(blindRequestStatus()).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("V12 작성자가 게시중단된 자기 리뷰에 삭제 거부하면 200이고 리뷰·요청 상태는 그대로다")
    void authorRejectsDeletion() throws Exception {
        perform(post(BLIND_REJECT_PATH, blindedReviewId), authorId)
            .andExpect(status().isOk());

        assertThat(reviewCount(blindedReviewId)).isEqualTo(1);
        assertThat(blindRequestStatus()).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("V13 다른 회원이 남의 주문 상품으로 리뷰 작성 정보를 조회하면 403 REVIEW_ORDER_ACCESS_DENIED이고 주문 정보가 없다")
    void otherMemberCannotReadReviewWriteInfo() throws Exception {
        perform(get(WRITE_INFO_PATH, orderProductId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("REVIEW_ORDER_ACCESS_DENIED"))
            .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("V14 주문자가 자기 주문 상품으로 리뷰 작성 정보를 조회하면 200이다")
    void ordererReadsReviewWriteInfo() throws Exception {
        perform(get(WRITE_INFO_PATH, orderProductId), authorId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").exists());
    }

    private MockHttpServletRequestBuilder updateReview() {
        String body = """
            {"tasteRating":%d,"amountRating":%d,"priceRating":%d,"content":"%s"}"""
            .formatted(UPDATED_RATING, UPDATED_RATING, UPDATED_RATING, UPDATED_CONTENT);
        return put(REVIEW_PATH, reviewId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    }

    private MockHttpServletRequestBuilder updateMenuReview() {
        String body = """
            {"rating":%d,"comment":"고친 메뉴 평가"}""".formatted(UPDATED_RATING);
        return put(MENU_REVIEW_PATH, menuReviewId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, long memberId) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId))));
    }

    private String reviewContent() {
        return jdbc.queryForObject("SELECT content FROM REVIEW WHERE id = ?", String.class, reviewId);
    }

    private double reviewTasteRating() {
        return jdbc.queryForObject("SELECT taste_rating FROM REVIEW WHERE id = ?", Double.class, reviewId);
    }

    private int reviewCount(long targetReviewId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM REVIEW WHERE id = ?", Integer.class, targetReviewId);
    }

    private int menuReviewRating() {
        return jdbc.queryForObject("SELECT rating FROM MENU_REVIEW WHERE id = ?", Integer.class, menuReviewId);
    }

    private int menuReviewCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM MENU_REVIEW WHERE id = ?", Integer.class, menuReviewId);
    }

    private String blindRequestStatus() {
        return jdbc.queryForObject("SELECT status FROM REVIEW_BLIND_REQUEST WHERE id = ?", String.class, blindRequestId);
    }
}
