package com.tastyhouse.adminapi.integration.coupon;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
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

class CouponIssueIntegrationTest extends IntegrationTestSupport {

    private static final String ISSUE_PATH = "/api/coupons/v1/{id}/issues";

    @Test
    @DisplayName("I1 회원 1·원장 1로 발급하면 200이고 data가 회원 쿠폰 id이며 미사용 MEMBER_COUPON 1행이 생긴다")
    void issueCreatesSingleUnusedMemberCoupon() throws Exception {
        long memberId = fixtures.insertMember("coupon-issue");
        long couponId = fixtures.insertAmountCoupon("발급 쿠폰", 1_000);

        MvcResult result = issue(couponId, memberId, adminToken())
            .andExpect(status().isOk())
            .andReturn();

        Long memberCouponId = jdbc.queryForObject(
            "SELECT id FROM MEMBER_COUPON WHERE member_id = ? AND coupon_id = ?", Long.class, memberId, couponId);
        assertThat(result.getResponse().getContentAsString()).contains("\"data\":" + memberCouponId);
        assertThat(memberCouponCount(memberId, couponId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
            "SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId))
            .isFalse();
    }

    @Test
    @DisplayName("I2 같은 회원·원장으로 순차 재발급하면 409 COUPON_ALREADY_ISSUED이고 MEMBER_COUPON은 1행 그대로다")
    void sequentialDuplicateIssueIsRejected() throws Exception {
        long memberId = fixtures.insertMember("coupon-reissue");
        long couponId = fixtures.insertAmountCoupon("재발급 쿠폰", 1_000);
        String token = adminToken();

        issue(couponId, memberId, token)
            .andExpect(status().isOk());
        issue(couponId, memberId, token)
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("COUPON_ALREADY_ISSUED"));

        assertThat(memberCouponCount(memberId, couponId)).isEqualTo(1);
    }

    @RepeatedTest(5)
    @DisplayName("I3 같은 회원·원장 발급 두 건을 동시에 보내면 200 1건·409 COUPON_ALREADY_ISSUED 1건이고 500 없이 MEMBER_COUPON 1행이다")
    void concurrentDuplicateIssueReturnsConflictNotServerError() throws Exception {
        long memberId = fixtures.insertMember("coupon-concurrent");
        long couponId = fixtures.insertAmountCoupon("동시 발급 쿠폰", 1_000);
        String token = adminToken();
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
                    return issue(couponId, memberId, token).andReturn();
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

            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
            assertThat(bodies).anySatisfy(body -> assertThat(body).contains("COUPON_ALREADY_ISSUED"));
        } finally {
            executor.shutdownNow();
        }

        assertThat(memberCouponCount(memberId, couponId)).isEqualTo(1);
    }

    private String adminToken() {
        return tokens.superAdmin(fixtures.seedAccountId());
    }

    private ResultActions issue(long couponId, long memberId, String token) throws Exception {
        return mockMvc.perform(post(ISSUE_PATH, couponId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"memberId":%d}
                """.formatted(memberId)));
    }

    private Integer memberCouponCount(long memberId, long couponId) {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM MEMBER_COUPON WHERE member_id = ? AND coupon_id = ?", Integer.class, memberId, couponId);
    }
}
