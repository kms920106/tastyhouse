package com.tastyhouse.ceoapi.integration.reservation;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReservationRejectAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String REJECT_PATH = "/api/shops/v1/{id}/reservations/{reservationId}/reject";
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);
    private static final int SLOT_CAPACITY = 10;

    private final LocalDate reservationDate = LocalDate.now().plusDays(7);

    private long ownerCeoId;
    private long otherCeoId;
    private long memberId;
    private long shopId;
    private long slotId;
    private long reservationId;
    private long otherShopSlotId;
    private long otherShopReservationId;

    @BeforeEach
    void seedReservations() {
        ownerCeoId = fixtures.insertCeo("authz-ceo-p");
        otherCeoId = fixtures.insertCeo("authz-ceo-q");
        memberId = fixtures.insertMember("authz-member-a");
        shopId = fixtures.insertShop(ownerCeoId, "예약 인가 통합 테스트 가게 1");
        long otherShopId = fixtures.insertShop(otherCeoId, "예약 인가 통합 테스트 가게 2");
        slotId = fixtures.insertReservationSlot(shopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        otherShopSlotId = fixtures.insertReservationSlot(otherShopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        reservationId = fixtures.insertPendingReservation(memberId, shopId, reservationDate, RESERVATION_TIME);
        otherShopReservationId = fixtures.insertPendingReservation(memberId, otherShopId, reservationDate, RESERVATION_TIME);
    }

    @Test
    @DisplayName("R1 토큰 없이 예약을 거절하면 401 AUTH_REQUIRED이고 예약은 PENDING 그대로다")
    void withoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(patch(REJECT_PATH, shopId, reservationId))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").value("AUTH_REQUIRED"));

        assertReservationUntouched();
    }

    @Test
    @DisplayName("R2 다른 앱 키로 서명한 회원 토큰으로 거절하면 403이 아니라 401이고 예약은 PENDING 그대로다")
    void memberTokenSignedWithForeignKeyIsUnauthorized() throws Exception {
        reject(tokens.memberSignedWithForeignKey(memberId), reservationId)
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.errorCode").doesNotExist());

        assertReservationUntouched();
    }

    @Test
    @DisplayName("R3 CEO 키로 서명됐지만 권한이 ROLE_USER인 토큰으로 거절하면 403 ACCESS_DENIED다")
    void ceoKeyWithUserRoleIsDenied() throws Exception {
        reject(tokens.issue(ownerCeoId, "ROLE_USER"), reservationId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("ACCESS_DENIED"));

        assertReservationUntouched();
    }

    @Test
    @DisplayName("R4 다른 매장 점주가 남의 매장 예약을 거절하면 403 SHOP_ACCESS_DENIED다")
    void otherShopOwnerIsDenied() throws Exception {
        reject(tokens.ceo(otherCeoId), reservationId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertReservationUntouched();
    }

    @Test
    @DisplayName("R5 자기 매장 경로로 남의 매장 예약을 거절하면 존재를 숨기는 404 RESERVATION_NOT_FOUND다")
    void reservationOfOtherShopIsHiddenAsNotFound() throws Exception {
        reject(tokens.ceo(ownerCeoId), otherShopReservationId)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_NOT_FOUND"));

        assertReservation(otherShopReservationId, "PENDING");
        assertReservedCount(otherShopSlotId, 1);
    }

    @Test
    @DisplayName("R6 매장 점주가 자기 매장 예약을 거절하면 200이고 REJECTED로 바뀌며 슬롯을 1건 반납한다")
    void ownerRejectsReservation() throws Exception {
        reject(tokens.ceo(ownerCeoId), reservationId)
            .andExpect(status().isOk());

        assertReservation(reservationId, "REJECTED");
        assertReservedCount(slotId, 0);
    }

    @Test
    @DisplayName("R7 이미 거절한 예약을 다시 거절하면 400 RESERVATION_INVALID_STATUS이고 슬롯을 이중 반납하지 않는다")
    void repeatedRejectDoesNotReleaseSlotTwice() throws Exception {
        String ownerToken = tokens.ceo(ownerCeoId);
        reject(ownerToken, reservationId)
            .andExpect(status().isOk());
        assertReservedCount(slotId, 0);
        occupyReleasedSlot();

        reject(ownerToken, reservationId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_INVALID_STATUS"));

        assertReservation(reservationId, "REJECTED");
        assertReservedCount(slotId, 1);
    }

    private void occupyReleasedSlot() {
        jdbc.update("UPDATE RESERVATION_SLOT SET reserved_count = 1 WHERE id = ?", slotId);
    }

    private ResultActions reject(String token, long targetReservationId) throws Exception {
        return mockMvc.perform(patch(REJECT_PATH, shopId, targetReservationId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private void assertReservationUntouched() {
        assertReservation(reservationId, "PENDING");
        assertReservedCount(slotId, 1);
    }

    private void assertReservation(long reservationId, String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT status FROM RESERVATION WHERE id = ?", String.class, reservationId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private void assertReservedCount(long slotId, int expected) {
        Integer actual = jdbc.queryForObject("SELECT reserved_count FROM RESERVATION_SLOT WHERE id = ?", Integer.class, slotId);
        assertThat(actual).isEqualTo(expected);
    }
}
