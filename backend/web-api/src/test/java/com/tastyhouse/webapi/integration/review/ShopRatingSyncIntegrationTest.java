package com.tastyhouse.webapi.integration.review;

import java.time.Duration;
import java.util.Objects;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopRatingSyncIntegrationTest extends IntegrationTestSupport {

    private static final String REVIEWS_PATH = "/api/reviews/v1";
    private static final String REVIEW_PATH = "/api/reviews/v1/{id}";
    private static final String SHOP_PATH = "/api/shops/v1/{id}";
    private static final double STALE_RATING = 4.5;
    private static final Duration SYNC_TIMEOUT = Duration.ofSeconds(5);
    private static final long POLL_INTERVAL_MILLIS = 100;

    private long shopId;
    private long productId;
    private String bearer;

    @BeforeEach
    void seedShopWithStaleRating() {
        long memberId = fixtures.insertMember("shop-rating-sync-member");
        shopId = fixtures.insertShop("평점 동기화 테스트 가게", fixtures.insertStation("평점 동기화 역"));
        productId = fixtures.insertProduct(shopId, "평점 동기화 메뉴", 10_000);
        jdbc.update("UPDATE SHOP SET rating = ? WHERE id = ?", STALE_RATING, shopId);
        bearer = tokens.bearer(tokens.member(memberId));
    }

    @Test
    @DisplayName("S1 리뷰를 등록·수정·삭제하면 커밋 뒤 가게 평점이 차례로 리뷰 평균, 고친 평균, NULL로 바뀐다")
    void shopRatingFollowsReviewLifecycle() throws Exception {
        long reviewId = createReview(1, false);
        awaitRating(1.0);
        mockMvc.perform(get(SHOP_PATH, shopId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.rating").value(1.0));

        perform(put(REVIEW_PATH, reviewId).contentType(MediaType.APPLICATION_JSON).content(ratingBody(5, false)));
        awaitRating(5.0);

        perform(delete(REVIEW_PATH, reviewId));
        awaitRating(null);
    }

    @Test
    @DisplayName("S2 사장님만보기 리뷰는 가게 평점에 들어가지 않는다")
    void ownerOnlyReviewIsExcluded() throws Exception {
        createReview(3, false);
        awaitRating(3.0);

        createReview(1, true);
        createReview(4, false);

        awaitRating(3.5);
    }

    private long createReview(int rating, boolean ownerOnly) throws Exception {
        String response = perform(
            post(REVIEWS_PATH).contentType(MediaType.APPLICATION_JSON).content(ratingBody(rating, ownerOnly)));
        return ((Number) JsonPath.read(response, "$.data")).longValue();
    }

    private String ratingBody(int rating, boolean ownerOnly) {
        return """
            {"productId":%d,"tasteRating":%d,"amountRating":%d,"priceRating":%d,"content":"평점 동기화","ownerOnly":%b}
            """.formatted(productId, rating, rating, rating, ownerOnly);
    }

    private String perform(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, bearer))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    }

    private void awaitRating(Double expected) throws InterruptedException {
        long deadline = System.nanoTime() + SYNC_TIMEOUT.toNanos();
        while (!Objects.equals(rating(), expected) && System.nanoTime() < deadline) {
            Thread.sleep(POLL_INTERVAL_MILLIS);
        }
        assertThat(rating()).isEqualTo(expected);
    }

    private Double rating() {
        return jdbc.queryForObject("SELECT rating FROM SHOP WHERE id = ?", Double.class, shopId);
    }
}
