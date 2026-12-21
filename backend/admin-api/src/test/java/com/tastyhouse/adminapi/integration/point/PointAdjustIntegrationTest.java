package com.tastyhouse.adminapi.integration.point;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PointAdjustIntegrationTest extends IntegrationTestSupport {

    private static final String EARN_PATH = "/api/points/v1/members/{memberId}/earn";
    private static final String DEDUCT_PATH = "/api/points/v1/members/{memberId}/deduct";
    private static final int INITIAL_BALANCE = 1_000;

    @Test
    @DisplayName("J1 잔액 1,000인 회원에게 500을 적립하면 200이고 잔액 1,500, EARNED·500·사유 이력 1행이 남는다")
    void earnAddsBalanceAndHistory() throws Exception {
        long memberId = memberWithBalance("point-earn", INITIAL_BALANCE);

        earn(memberId, tokens.superAdmin(fixtures.seedAccountId()), adjustBody(500, "보상"))
            .andExpect(status().isOk());

        assertThat(balance(memberId)).isEqualTo(1_500);
        assertThat(historyCount(memberId)).isEqualTo(1);
        assertThat(jdbc.queryForMap(
            "SELECT point_type, point_amount, reason FROM POINT_HISTORY WHERE member_id = ?", memberId))
            .containsEntry("point_type", "EARNED")
            .containsEntry("point_amount", 500)
            .containsEntry("reason", "보상");
    }

    @Test
    @DisplayName("J2 없는 회원 id에 적립하면 404 MEMBER_NOT_FOUND이고 그 회원 id의 포인트·이력 행이 생기지 않는다")
    void earnToMissingMemberIsRejected() throws Exception {
        long existingMemberId = fixtures.insertMember("point-existing");
        long missingMemberId = existingMemberId + 1_000;

        earn(missingMemberId, tokens.superAdmin(fixtures.seedAccountId()), adjustBody(500, "보상"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("MEMBER_NOT_FOUND"));

        assertThat(pointRowCount(missingMemberId)).isZero();
        assertThat(historyCount(missingMemberId)).isZero();
    }

    @Test
    @DisplayName("J3 포인트 행이 없는 실제 회원에게 500을 적립하면 200이고 포인트 행이 생겨 잔액 500이 된다")
    void earnCreatesPointRowForRealMember() throws Exception {
        long memberId = fixtures.insertMember("point-first-earn");

        earn(memberId, tokens.superAdmin(fixtures.seedAccountId()), adjustBody(500, "첫 지급"))
            .andExpect(status().isOk());

        assertThat(balance(memberId)).isEqualTo(500);
        assertThat(historyCount(memberId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT point_type FROM POINT_HISTORY WHERE member_id = ?", String.class, memberId))
            .isEqualTo("EARNED");
    }

    @Test
    @DisplayName("J4 잔액 1,000에서 400을 차감하면 200이고 잔액 600, USE·-400 이력 1행이 남는다")
    void deductSubtractsBalanceAndRecordsUse() throws Exception {
        long memberId = memberWithBalance("point-deduct", INITIAL_BALANCE);

        deduct(memberId, adjustBody(400, "회수"))
            .andExpect(status().isOk());

        assertThat(balance(memberId)).isEqualTo(600);
        assertThat(historyCount(memberId)).isEqualTo(1);
        assertThat(jdbc.queryForMap(
            "SELECT point_type, point_amount, reason FROM POINT_HISTORY WHERE member_id = ?", memberId))
            .containsEntry("point_type", "USE")
            .containsEntry("point_amount", -400)
            .containsEntry("reason", "회수");
    }

    @Test
    @DisplayName("J5 잔액 1,000에서 1,500을 차감하면 400 POINT_INSUFFICIENT이고 잔액과 이력이 그대로다")
    void deductOverBalanceIsRejected() throws Exception {
        long memberId = memberWithBalance("point-insufficient", INITIAL_BALANCE);

        deduct(memberId, adjustBody(1_500, "회수"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("POINT_INSUFFICIENT"));

        assertThat(balance(memberId)).isEqualTo(INITIAL_BALANCE);
        assertThat(historyCount(memberId)).isZero();
    }

    @Test
    @DisplayName("J6 포인트 행이 없는 회원에게서 100을 차감하면 404 POINT_NOT_FOUND이고 행이 생기지 않는다")
    void deductWithoutPointRowIsRejected() throws Exception {
        long memberId = fixtures.insertMember("point-no-row");

        deduct(memberId, adjustBody(100, "회수"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("POINT_NOT_FOUND"));

        assertThat(pointRowCount(memberId)).isZero();
        assertThat(historyCount(memberId)).isZero();
    }

    @Test
    @DisplayName("J7 잔액 1,000에 600 차감 두 건을 동시에 보내면 200 1건·400 POINT_INSUFFICIENT 1건이고 잔액 400, USE 이력 1행이다")
    void concurrentDeductsAreSerialized() throws Exception {
        long memberId = memberWithBalance("point-concurrent", INITIAL_BALANCE);
        String token = tokens.superAdmin(fixtures.seedAccountId());
        int requestCount = 2;
        CountDownLatch ready = new CountDownLatch(requestCount);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(requestCount);
        List<Future<MvcResult>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < requestCount; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(post(DEDUCT_PATH, memberId)
                        .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(adjustBody(600, "동시 회수"))).andReturn();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<Integer> statuses = new ArrayList<>();
            List<String> bodies = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(30, TimeUnit.SECONDS);
                statuses.add(result.getResponse().getStatus());
                bodies.add(result.getResponse().getContentAsString());
            }

            assertThat(statuses).containsExactlyInAnyOrder(200, 400);
            assertThat(bodies).anySatisfy(body -> assertThat(body).contains("POINT_INSUFFICIENT"));
        } finally {
            executor.shutdownNow();
        }

        assertThat(balance(memberId)).isEqualTo(400);
        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'USE'", Integer.class, memberId))
            .isEqualTo(1);
    }

    @Test
    @DisplayName("J8 금액 0 또는 빈 사유로 적립하면 각각 400이고 잔액과 이력이 그대로다")
    void invalidEarnRequestIsRejected() throws Exception {
        long memberId = memberWithBalance("point-invalid", INITIAL_BALANCE);
        String token = tokens.superAdmin(fixtures.seedAccountId());

        earn(memberId, token, adjustBody(0, "보상"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));
        earn(memberId, token, adjustBody(100, ""))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));

        assertThat(balance(memberId)).isEqualTo(INITIAL_BALANCE);
        assertThat(historyCount(memberId)).isZero();
    }

    @Test
    @DisplayName("J9 admin 키로 서명했지만 ROLE_USER인 토큰으로 적립하면 403 ACCESS_DENIED이고 잔액이 그대로다")
    void nonAdminRoleCannotEarn() throws Exception {
        long memberId = memberWithBalance("point-forbidden", INITIAL_BALANCE);

        earn(memberId, tokens.issue(fixtures.seedAccountId(), "ROLE_USER"), adjustBody(500, "보상"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        assertThat(balance(memberId)).isEqualTo(INITIAL_BALANCE);
        assertThat(historyCount(memberId)).isZero();
    }

    private long memberWithBalance(String username, int balance) {
        long memberId = fixtures.insertMember(username);
        fixtures.insertPoint(memberId, balance);
        return memberId;
    }

    private ResultActions earn(long memberId, String token, String body) throws Exception {
        return mockMvc.perform(post(EARN_PATH, memberId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private ResultActions deduct(long memberId, String body) throws Exception {
        return mockMvc.perform(post(DEDUCT_PATH, memberId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.superAdmin(fixtures.seedAccountId())))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private String adjustBody(int amount, String reason) {
        return """
            {"amount":%d,"reason":"%s"}
            """.formatted(amount, reason);
    }

    private Integer balance(long memberId) {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private Integer pointRowCount(long memberId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private Integer historyCount(long memberId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM POINT_HISTORY WHERE member_id = ?", Integer.class, memberId);
    }
}
