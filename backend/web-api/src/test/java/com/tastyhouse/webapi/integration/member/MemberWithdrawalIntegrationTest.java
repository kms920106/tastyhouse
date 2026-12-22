package com.tastyhouse.webapi.integration.member;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberWithdrawalIntegrationTest extends IntegrationTestSupport {

    private static final String WITHDRAW_PATH = "/api/members/v1/me";
    private static final String ORDER_IN_PROGRESS_ERROR = "WITHDRAWAL_ORDER_IN_PROGRESS";
    private static final int AMOUNT = 10_000;

    private long memberId;
    private long shopId;

    @BeforeEach
    void seedMemberAndShop() {
        memberId = fixtures.insertMember("withdraw-member");
        shopId = fixtures.insertShop("회원 탈퇴 통합 테스트 가게");
    }

    @ParameterizedTest(name = "V1 {0} 주문이 있는 회원이 탈퇴하면 409 WITHDRAWAL_ORDER_IN_PROGRESS다")
    @ValueSource(strings = {"PENDING", "CONFIRMED", "PREPARING"})
    @DisplayName("V1 진행 중 주문(결제 전·결제 완료·조리 중)이 있으면 409 WITHDRAWAL_ORDER_IN_PROGRESS이고 회원은 ACTIVE, 탈퇴 이력 0행이다")
    void inProgressOrderRejectsWithdrawal(String orderStatus) throws Exception {
        fixtures.insertOrder(memberId, shopId, "INTEGRATION-WITHDRAW-1-" + orderStatus, orderStatus, AMOUNT);

        withdraw()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(ORDER_IN_PROGRESS_ERROR));

        assertMemberStatus("ACTIVE");
        assertThat(withdrawalCount()).isZero();
    }

    @Test
    @DisplayName("V2 삭제 표시(is_deleted=1)된 PENDING 주문도 진행 중으로 세어 409 WITHDRAWAL_ORDER_IN_PROGRESS다")
    void deletedPendingOrderStillRejectsWithdrawal() throws Exception {
        long orderId = fixtures.insertPendingOrder(memberId, shopId, "INTEGRATION-WITHDRAW-2", AMOUNT);
        jdbc.update("UPDATE ORDERS SET is_deleted = 1 WHERE id = ?", orderId);

        withdraw()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value(ORDER_IN_PROGRESS_ERROR));

        assertMemberStatus("ACTIVE");
        assertThat(withdrawalCount()).isZero();
    }

    @Test
    @DisplayName("V3 대조: 끝난 주문(COMPLETED·CANCELLED)만 있으면 200이고 회원 DELETED, 탈퇴 이력 1행이다")
    void finishedOrdersAllowWithdrawal() throws Exception {
        fixtures.insertOrder(memberId, shopId, "INTEGRATION-WITHDRAW-3-COMPLETED", "COMPLETED", AMOUNT);
        fixtures.insertOrder(memberId, shopId, "INTEGRATION-WITHDRAW-3-CANCELLED", "CANCELLED", AMOUNT);

        withdraw()
            .andExpect(status().isOk());

        assertMemberStatus("DELETED");
        assertThat(withdrawalCount()).isEqualTo(1);
    }

    private ResultActions withdraw() throws Exception {
        return mockMvc.perform(delete(WITHDRAW_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"reason":"OTHER","reasonDetail":"통합 테스트 탈퇴"}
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
