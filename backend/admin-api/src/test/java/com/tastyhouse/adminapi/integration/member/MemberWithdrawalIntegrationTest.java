package com.tastyhouse.adminapi.integration.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberWithdrawalIntegrationTest extends IntegrationTestSupport {

    private static final String WITHDRAW_PATH = "/api/members/v1/{id}/withdrawal";
    private static final int PRODUCT_AMOUNT = 20_000;
    private static final int COUPON_DISCOUNT = 1_000;

    private long memberId;
    private long shopId;
    private long memberCouponId;

    @BeforeEach
    void seedMemberAndShop() {
        memberId = fixtures.insertMember("admin-withdraw-member");
        shopId = fixtures.insertShop("관리자 강제 탈퇴 통합 테스트 가게");
        long couponId = fixtures.insertAmountCoupon("강제 탈퇴 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUsedMemberCoupon(memberId, couponId);
    }

    @Test
    @DisplayName("A1 결제 완료(CONFIRMED) 주문이 있는 회원을 관리자가 강제 탈퇴하면 409 WITHDRAWAL_ORDER_IN_PROGRESS이고 회원은 ACTIVE, 탈퇴 이력 0행이다")
    void confirmedOrderRejectsAdminWithdrawal() throws Exception {
        insertOrder("INTEGRATION-ADMIN-WITHDRAW-1", "CONFIRMED");

        withdrawByAdmin()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("WITHDRAWAL_ORDER_IN_PROGRESS"));

        assertMemberStatus("ACTIVE");
        assertThat(withdrawalCount()).isZero();
    }

    @Test
    @DisplayName("A2 대조: CANCELLED 주문만 있는 회원을 관리자가 강제 탈퇴하면 200이고 회원 DELETED, 탈퇴 이력 1행이다")
    void cancelledOrderAllowsAdminWithdrawal() throws Exception {
        insertOrder("INTEGRATION-ADMIN-WITHDRAW-2", "CANCELLED");

        withdrawByAdmin()
            .andExpect(status().isOk());

        assertMemberStatus("DELETED");
        assertThat(withdrawalCount()).isEqualTo(1);
    }

    private void insertOrder(String orderNumber, String orderStatus) {
        fixtures.insertDiscountedOrder(
            memberId, shopId, orderNumber, orderStatus,
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, 0
        );
    }

    private ResultActions withdrawByAdmin() throws Exception {
        return mockMvc.perform(post(WITHDRAW_PATH, memberId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.superAdmin(fixtures.seedAccountId())))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"reason":"OTHER","reasonDetail":"관리자 강제 탈퇴 통합 테스트"}
                """));
    }

    private void assertMemberStatus(String expected) {
        String actual = jdbc.queryForObject("SELECT member_status FROM MEMBER WHERE id = ?", String.class, memberId);
        assertThat(actual).isEqualTo(expected);
    }

    private int withdrawalCount() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM MEMBER_WITHDRAWAL WHERE member_id = ?", Integer.class, memberId);
        return count == null ? 0 : count;
    }
}
