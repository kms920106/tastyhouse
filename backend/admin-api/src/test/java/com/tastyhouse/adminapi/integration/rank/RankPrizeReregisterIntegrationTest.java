package com.tastyhouse.adminapi.integration.rank;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.adminapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class RankPrizeReregisterIntegrationTest extends IntegrationTestSupport {

    private static final String PERIOD_PRIZES_PATH = "/api/ranks/v1/periods/{id}/prizes";
    private static final String PRIZE_PATH = "/api/ranks/v1/prizes/{prizeId}";
    private static final String RANK_DUPLICATED = "\"errorCode\":\"RANK_PRIZE_RANK_DUPLICATED\"";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long periodId;
    private String bearer;

    @BeforeEach
    void seedPeriod() {
        periodId = fixtures.insertRankPeriod();
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("R1 삭제한 등수에 경품을 다시 등록할 수 있고, 한 번 더 삭제한 뒤에도 등록할 수 있다")
    void deletedRankCanBeRegisteredRepeatedly() throws Exception {
        deletePrize(registerPrize(1, "노트북"));
        deletePrize(registerPrize(1, "태블릿"));
        registerPrize(1, "이어폰");

        assertThat(prizeCount(1, 0)).isEqualTo(1);
        assertThat(prizeCount(1, 1)).isEqualTo(2);
    }

    @Test
    @DisplayName("R2 살아 있는 경품과 같은 등수로 등록하면 409 RANK_PRIZE_RANK_DUPLICATED이고 경품이 늘지 않는다")
    void registeringActiveRankIsRejected() throws Exception {
        registerPrize(1, "노트북");

        MockHttpServletResponse response = requestRegister(1, "태블릿");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains(RANK_DUPLICATED);
        assertThat(prizeCount(1, 0)).isEqualTo(1);
    }

    @Test
    @DisplayName("R3 다른 살아 있는 경품의 등수로 수정하면 409 RANK_PRIZE_RANK_DUPLICATED이고 원래 등수와 이름이 남는다")
    void movingToActiveRankIsRejected() throws Exception {
        registerPrize(1, "노트북");
        long secondPrizeId = registerPrize(2, "태블릿");

        MockHttpServletResponse response = requestUpdate(secondPrizeId, 1, "태블릿 수정");

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains(RANK_DUPLICATED);
        assertThat(prizeRank(secondPrizeId)).isEqualTo(2);
        assertThat(prizeName(secondPrizeId)).isEqualTo("태블릿");
    }

    @Test
    @DisplayName("R4 대조: 등수를 그대로 두고 이름만 수정하거나 삭제되어 빈 등수로 옮기면 200이다")
    void keepingOwnRankOrMovingToEmptyRankSucceeds() throws Exception {
        deletePrize(registerPrize(1, "노트북"));
        long secondPrizeId = registerPrize(2, "태블릿");

        assertThat(requestUpdate(secondPrizeId, 2, "태블릿 수정").getStatus()).isEqualTo(200);
        assertThat(prizeRank(secondPrizeId)).isEqualTo(2);
        assertThat(prizeName(secondPrizeId)).isEqualTo("태블릿 수정");

        assertThat(requestUpdate(secondPrizeId, 1, "태블릿 수정").getStatus()).isEqualTo(200);
        assertThat(prizeRank(secondPrizeId)).isEqualTo(1);
    }

    @Test
    @DisplayName("R5 다른 연결이 같은 등수를 INSERT하고 미커밋인 사이 등록이 기다렸다가(LOCK WAIT 관측) 커밋 뒤 409이고 살아 있는 경품은 1건이다")
    void concurrentRegistrationOfSameRankIsRejected() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection rival = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            rival.setAutoCommit(false);
            insertPrize(rival);

            pending = executor.submit(() -> requestRegister(1, "태블릿"));
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            rival.commit();
            finished = true;

            MockHttpServletResponse response = pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getContentAsString()).contains(RANK_DUPLICATED);
            assertThat(prizeCount(1, 0)).isEqualTo(1);
        } finally {
            if (!finished) {
                rollbackQuietly(rival);
            }
            rival.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private long registerPrize(int prizeRank, String name) throws Exception {
        MockHttpServletResponse response = requestRegister(prizeRank, name);
        assertThat(response.getStatus()).isEqualTo(200);
        return JsonPath.<Number>read(response.getContentAsString(), "$.data").longValue();
    }

    private void deletePrize(long prizeId) throws Exception {
        MockHttpServletResponse response = mockMvc.perform(delete(PRIZE_PATH, prizeId)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andReturn()
            .getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private MockHttpServletResponse requestRegister(int prizeRank, String name) throws Exception {
        return mockMvc.perform(post(PERIOD_PRIZES_PATH, periodId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(prizeBody(prizeRank, name)))
            .andReturn()
            .getResponse();
    }

    private MockHttpServletResponse requestUpdate(long prizeId, int prizeRank, String name) throws Exception {
        return mockMvc.perform(put(PRIZE_PATH, prizeId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(prizeBody(prizeRank, name)))
            .andReturn()
            .getResponse();
    }

    private static String prizeBody(int prizeRank, String name) {
        return """
            {"prizeRank":%d,"name":"%s","brand":"시험 브랜드","imageFileId":null}
            """.formatted(prizeRank, name);
    }

    private void insertPrize(Connection connection) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
            "INSERT INTO RANK_PRIZE (rank_id, prize_rank, name, brand, is_deleted, created_at, updated_at) "
                + "VALUES (?, 1, '노트북', '시험 브랜드', 0, NOW(), NOW())"
        )) {
            insert.setLong(1, periodId);
            assertThat(insert.executeUpdate()).isEqualTo(1);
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

    private Integer prizeCount(int prizeRank, int deleted) {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM RANK_PRIZE WHERE rank_id = ? AND prize_rank = ? AND is_deleted = ?",
            Integer.class, periodId, prizeRank, deleted
        );
    }

    private Integer prizeRank(long prizeId) {
        return jdbc.queryForObject("SELECT prize_rank FROM RANK_PRIZE WHERE id = ?", Integer.class, prizeId);
    }

    private String prizeName(long prizeId) {
        return jdbc.queryForObject("SELECT name FROM RANK_PRIZE WHERE id = ?", String.class, prizeId);
    }
}
