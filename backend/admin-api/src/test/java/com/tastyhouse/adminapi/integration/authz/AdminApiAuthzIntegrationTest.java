package com.tastyhouse.adminapi.integration.authz;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.out.PgCancelResult;
import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminApiAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String MEMBER_DETAIL_PATH = "/api/members/v1/{id}";
    private static final String ORDER_STATUS_PATH = "/api/orders/v1/{id}/status";
    private static final String ADMIN_CREATE_PATH = "/api/admins/v1";
    private static final String LOGIN_PATH = "/api/auth/v1/login";
    private static final String REFRESH_PATH = "/api/auth/v1/refresh";
    private static final String ACTIVE = "ACTIVE";
    private static final String INACTIVE = "INACTIVE";
    private static final String ADMIN = "ADMIN";
    private static final String SUPER_ADMIN = "SUPER_ADMIN";
    private static final String UNUSED_ENCODED_PASSWORD = "unused-encoded-password";
    private static final String REFRESH_ADMIN_PASSWORD = "authz-refresh-password-1";
    private static final String PG_TID = "integration-authz-payment-key";
    private static final String PG_ORDER_ID = "integration-authz-pg-order-1";
    private static final String NEW_ADMIN_USERNAME = "authz-new-admin";
    private static final int PRODUCT_AMOUNT = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int USED_POINT = 500;
    private static final int FINAL_AMOUNT = PRODUCT_AMOUNT - COUPON_DISCOUNT - USED_POINT;
    private static final int POINT_BALANCE_AFTER_USE = 500;

    private long memberId;
    private long orderId;
    private long memberCouponId;
    private long seedAdminId;

    @BeforeEach
    void seedMemberAndPaidOrder() {
        seedAdminId = fixtures.seedAccountId();
        memberId = fixtures.insertMember("authz-member");
        long shopId = fixtures.insertShop("권한 통합 테스트 가게");
        long couponId = fixtures.insertAmountCoupon("권한 테스트 쿠폰", COUPON_DISCOUNT);
        memberCouponId = fixtures.insertUsedMemberCoupon(memberId, couponId);
        fixtures.insertPoint(memberId, POINT_BALANCE_AFTER_USE);
        fixtures.insertPointUseHistory(memberId, USED_POINT);
        orderId = fixtures.insertDiscountedOrder(
            memberId, shopId, "INTEGRATION-AUTHZ-1", "CONFIRMED",
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, USED_POINT
        );
        fixtures.insertCompletedTossPayment(orderId, PG_TID, PG_ORDER_ID, FINAL_AMOUNT);
    }

    @Test
    @DisplayName("G1 토큰 없이 회원 상세를 조회하면 401 AUTH_REQUIRED다")
    void memberDetailWithoutTokenIsAuthRequired() throws Exception {
        mockMvc.perform(get(MEMBER_DETAIL_PATH, memberId))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));
    }

    @Test
    @DisplayName("G2 admin 키가 아닌 키로 서명한 ROLE_USER 토큰(web 대역)으로 회원 상세를 조회하면 401이고 errorCode가 없다")
    void foreignKeyUserTokenIsRejectedBySignature() throws Exception {
        getMemberDetail(tokens.signedWithForeignKey(memberId, "ROLE_USER"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").doesNotExist());
    }

    @Test
    @DisplayName("G3 admin 키가 아닌 키로 서명하면서 ROLE_ADMIN을 주장하는 위조 토큰은 회원 상세·주문 취소 모두 401이고 PG 취소 0회·결제·주문·정산이 그대로다")
    void forgedAdminTokenIsRejectedOnMemberDetailAndOrderCancel() throws Exception {
        String forgedAdminToken = tokens.signedWithForeignKey(seedAdminId, "ROLE_ADMIN");

        getMemberDetail(forgedAdminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").doesNotExist());

        cancelOrder(forgedAdminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").doesNotExist());

        assertOrderCancelUntouched();
    }

    @Test
    @DisplayName("G4 admin 키가 아닌 키로 서명한 ROLE_CEO 토큰(ceo 대역)으로 회원 상세를 조회하면 401이고 errorCode가 없다")
    void foreignKeyCeoTokenIsRejectedBySignature() throws Exception {
        getMemberDetail(tokens.signedWithForeignKey(seedAdminId, "ROLE_CEO"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").doesNotExist());
    }

    @Test
    @DisplayName("G5 admin 키로 서명했지만 ROLE_USER인 토큰으로 회원 상세를 조회하면 403 ACCESS_DENIED다")
    void adminKeyUserRoleIsForbidden() throws Exception {
        getMemberDetail(tokens.issue(seedAdminId, "ROLE_USER"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("G6 admin 키로 서명했지만 ROLE_CEO인 토큰으로 주문 취소하면 403 ACCESS_DENIED이고 PG 취소 0회·DB가 그대로다")
    void adminKeyCeoRoleCannotCancelOrder() throws Exception {
        cancelOrder(tokens.issue(seedAdminId, "ROLE_CEO"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        assertOrderCancelUntouched();
    }

    @Test
    @DisplayName("G7 refresh 토큰을 access 토큰처럼 써서 회원 상세를 조회하면 401이고 errorCode가 없다")
    void refreshTokenIsRejectedAsAccessToken() throws Exception {
        getMemberDetail(tokens.refresh(seedAdminId))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").doesNotExist());
    }

    @Test
    @DisplayName("G8 대조: ROLE_ADMIN 관리자 토큰이면 회원 상세 200, 주문 취소 200이고 PG 취소 1회·결제 CANCELLED다")
    void adminTokenIsAllowedOnMemberDetailAndOrderCancel() throws Exception {
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any(), anyInt()))
            .willReturn(new PgCancelResult(true, null, null, null));
        long adminId = fixtures.insertAdmin("authz-admin", UNUSED_ENCODED_PASSWORD, ADMIN, ACTIVE);
        String adminToken = tokens.admin(adminId);

        getMemberDetail(adminToken)
            .andExpect(status().isOk());

        cancelOrder(adminToken)
            .andExpect(status().isOk());

        verify(pgPaymentGatewayPort, times(1)).cancelPayment(any(), any(), any(), anyInt());
        assertThat(paymentStatus()).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("G9 ROLE_ADMIN 토큰으로 SUPER_ADMIN 전용 관리자 생성을 호출하면 403 ACCESS_DENIED이고 ADMIN 행 수가 그대로다")
    void adminRoleCannotCreateAdmin() throws Exception {
        long adminId = fixtures.insertAdmin("authz-admin", UNUSED_ENCODED_PASSWORD, ADMIN, ACTIVE);
        int adminCountBefore = adminCount();

        createAdmin(tokens.admin(adminId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        assertThat(adminCount()).isEqualTo(adminCountBefore);
    }

    @Test
    @DisplayName("G10 대조: ROLE_SUPER_ADMIN 토큰으로 관리자 생성을 호출하면 201이고 ADMIN 행이 1건 늘며 새 행의 role은 ADMIN이다")
    void superAdminRoleCreatesAdmin() throws Exception {
        int adminCountBefore = adminCount();

        createAdmin(tokens.issue(seedAdminId, "ROLE_SUPER_ADMIN"))
            .andExpect(status().isCreated());

        assertThat(adminCount()).isEqualTo(adminCountBefore + 1);
        String role = jdbc.queryForObject("SELECT role FROM ADMIN WHERE username = ?", String.class, NEW_ADMIN_USERNAME);
        assertThat(role).isEqualTo("ADMIN");
    }

    @Test
    @DisplayName("G11 SUPER_ADMIN 토큰을 받은 뒤 DB에서 ADMIN으로 강등되면 관리자 생성·회원 상세 모두 401 AUTH_REQUIRED이고 ADMIN 행 수가 그대로다")
    void demotedSuperAdminTokenIsAuthRequired() throws Exception {
        long adminId = fixtures.insertAdmin("authz-demoted", UNUSED_ENCODED_PASSWORD, SUPER_ADMIN, ACTIVE);
        String superAdminToken = tokens.superAdmin(adminId);
        fixtures.updateAdminRole(adminId, ADMIN);
        int adminCountBefore = adminCount();

        createAdmin(superAdminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));

        getMemberDetail(superAdminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));

        assertThat(adminCount()).isEqualTo(adminCountBefore);
    }

    @Test
    @DisplayName("G12 ADMIN 토큰을 받은 뒤 DB에서 INACTIVE가 되면 회원 상세·주문 취소 모두 401 AUTH_REQUIRED이고 PG 취소 0회·DB가 그대로다")
    void inactivatedAdminTokenIsAuthRequired() throws Exception {
        long adminId = fixtures.insertAdmin("authz-inactive", UNUSED_ENCODED_PASSWORD, ADMIN, ACTIVE);
        String adminToken = tokens.admin(adminId);
        fixtures.updateAdminStatus(adminId, INACTIVE);

        getMemberDetail(adminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));

        cancelOrder(adminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));

        assertOrderCancelUntouched();
    }

    @Test
    @DisplayName("G13 토큰의 관리자 행이 삭제되면 회원 상세가 401 AUTH_REQUIRED다")
    void deletedAdminTokenIsAuthRequired() throws Exception {
        long adminId = fixtures.insertAdmin("authz-deleted", UNUSED_ENCODED_PASSWORD, ADMIN, ACTIVE);
        String adminToken = tokens.admin(adminId);
        fixtures.deleteAdmin(adminId);

        getMemberDetail(adminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));
    }

    @Test
    @DisplayName("G14 ADMIN 토큰을 받은 뒤 DB에서 SUPER_ADMIN으로 승격돼도 권한을 조용히 넓히지 않고 회원 상세가 401 AUTH_REQUIRED다")
    void promotedAdminTokenIsAuthRequired() throws Exception {
        long adminId = fixtures.insertAdmin("authz-promoted", UNUSED_ENCODED_PASSWORD, ADMIN, ACTIVE);
        String adminToken = tokens.admin(adminId);
        fixtures.updateAdminRole(adminId, SUPER_ADMIN);

        getMemberDetail(adminToken)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));
    }

    @Test
    @DisplayName("G15 SUPER_ADMIN으로 로그인한 뒤 ADMIN으로 강등되고 refresh하면 새 토큰은 ADMIN 권한이라 회원 상세 200, 관리자 생성 403 ACCESS_DENIED이고 ADMIN 행 수가 그대로다")
    void refreshAfterDemotionIssuesCurrentRole() throws Exception {
        String username = "authz-refresh";
        long adminId = fixtures.insertAdmin(username, passwordEncoder.encode(REFRESH_ADMIN_PASSWORD), SUPER_ADMIN, ACTIVE);
        String loginBody = mockMvc.perform(post(LOGIN_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"username":"%s","password":"%s","rememberMe":false}
                    """.formatted(username, REFRESH_ADMIN_PASSWORD)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String refreshToken = JsonPath.read(loginBody, "$.data.refreshToken");
        fixtures.updateAdminRole(adminId, ADMIN);

        String refreshBody = mockMvc.perform(post(REFRESH_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"refreshToken":"%s"}
                    """.formatted(refreshToken)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        String refreshedAccessToken = JsonPath.read(refreshBody, "$.data.accessToken");
        int adminCountBefore = adminCount();

        getMemberDetail(refreshedAccessToken)
            .andExpect(status().isOk());

        createAdmin(refreshedAccessToken)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        assertThat(adminCount()).isEqualTo(adminCountBefore);
    }

    private ResultActions getMemberDetail(String token) throws Exception {
        return mockMvc.perform(get(MEMBER_DETAIL_PATH, memberId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions cancelOrder(String token) throws Exception {
        return mockMvc.perform(patch(ORDER_STATUS_PATH, orderId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"status":"CANCELLED"}
                """));
    }

    private ResultActions createAdmin(String token) throws Exception {
        return mockMvc.perform(post(ADMIN_CREATE_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"username":"%s","password":"authz-password-1","name":"권한 테스트 관리자","role":"ADMIN"}
                """.formatted(NEW_ADMIN_USERNAME)));
    }

    private void assertOrderCancelUntouched() {
        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any(), anyInt());
        assertThat(paymentStatus()).isEqualTo("COMPLETED");
        String orderStatus = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(orderStatus).isEqualTo("CONFIRMED");
        Integer settlementCount = jdbc.queryForObject("SELECT COUNT(*) FROM PAYMENT_BENEFIT_SETTLEMENT", Integer.class);
        assertThat(settlementCount).isZero();
        Boolean couponUsed = jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId);
        assertThat(couponUsed).isTrue();
        Integer pointBalance = jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
        assertThat(pointBalance).isEqualTo(POINT_BALANCE_AFTER_USE);
    }

    private String paymentStatus() {
        return jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE order_id = ?", String.class, orderId);
    }

    private int adminCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ADMIN", Integer.class);
    }
}
