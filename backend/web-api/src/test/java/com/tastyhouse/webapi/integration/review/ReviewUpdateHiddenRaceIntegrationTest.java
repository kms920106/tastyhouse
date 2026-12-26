package com.tastyhouse.webapi.integration.review;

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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class ReviewUpdateHiddenRaceIntegrationTest extends IntegrationTestSupport {

    private static final String REVIEW_PATH = "/api/reviews/v1/{id}";
    private static final String SEEDED_CONTENT = "숨김 경합 이전 내용";
    private static final String NEW_CONTENT = "숨김 경합 이후 내용";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long reviewId;
    private String bearer;

    @BeforeEach
    void seedReview() {
        long memberId = fixtures.insertMember("review-hidden-race-member");
        long shopId = fixtures.insertShop(
            "리뷰 숨김 경합 테스트 가게", fixtures.insertStation("리뷰 숨김 경합 역"));
        long productId = fixtures.insertProduct(shopId, "리뷰 숨김 경합 메뉴", 10_000);
        reviewId = fixtures.insertReview(memberId, shopId, productId, SEEDED_CONTENT, 4);
        bearer = tokens.bearer(tokens.member(memberId));
    }

    @Test
    @DisplayName("H1 리뷰 숨김 대역이 미커밋인 사이 작성자의 수정이 리뷰 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 새 내용과 숨김이 함께 남고, 숨긴 리뷰는 작성자에게도 감추므로 응답은 404 REVIEW_NOT_FOUND다")
    void reviewUpdateKeepsHidden() throws Exception {
        MockHttpServletResponse response = updateWhileAdminHoldsRow(true);

        assertThat(hidden()).isEqualTo(1);
        assertThat(content()).isEqualTo(NEW_CONTENT);
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"REVIEW_NOT_FOUND\"");
    }

    @Test
    @DisplayName("H2 대조: 리뷰 숨김 대역이 롤백하면 잠금 대기 뒤 200이고, 새 내용이 공개 상태로 남는다")
    void reviewUpdateAfterRollbackStaysVisible() throws Exception {
        MockHttpServletResponse response = updateWhileAdminHoldsRow(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(content()).isEqualTo(NEW_CONTENT);
        assertThat(hidden()).isZero();
    }

    private MockHttpServletResponse updateWhileAdminHoldsRow(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection admin = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            admin.setAutoCommit(false);
            hideReview(admin);

            pending = executor.submit(this::updateReview);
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

    private MockHttpServletResponse updateReview() throws Exception {
        String body = """
            {"tasteRating":5,"amountRating":5,"priceRating":5,"content":"%s","uploadedFileIds":[],"tags":[]}
            """.formatted(NEW_CONTENT);
        return mockMvc.perform(put(REVIEW_PATH, reviewId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void hideReview(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM REVIEW WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement("UPDATE REVIEW SET is_hidden = 1 WHERE id = ?")) {
            lock.setLong(1, reviewId);
            lock.executeQuery().close();
            update.setLong(1, reviewId);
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

    private String content() {
        return jdbc.queryForObject("SELECT content FROM REVIEW WHERE id = ?", String.class, reviewId);
    }

    private Integer hidden() {
        return jdbc.queryForObject("SELECT is_hidden FROM REVIEW WHERE id = ?", Integer.class, reviewId);
    }
}
