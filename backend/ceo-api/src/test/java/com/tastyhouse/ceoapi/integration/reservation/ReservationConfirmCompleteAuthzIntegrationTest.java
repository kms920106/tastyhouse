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

class ReservationConfirmCompleteAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String CONFIRM_PATH = "/api/shops/v1/{id}/reservations/{reservationId}/confirm";
    private static final String COMPLETE_PATH = "/api/shops/v1/{id}/reservations/{reservationId}/complete";
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);
    private static final int SLOT_CAPACITY = 10;

    private final LocalDate reservationDate = LocalDate.now().plusDays(7);

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long slotId;
    private long pendingReservationId;
    private long otherShopPendingReservationId;
    private long confirmedReservationId;
    private long otherShopConfirmedReservationId;

    @BeforeEach
    void seedReservations() {
        ownerCeoId = fixtures.insertCeo("authz-ceo-p");
        otherCeoId = fixtures.insertCeo("authz-ceo-q");
        long memberId = fixtures.insertMember("authz-member-a");
        long confirmedMemberId = fixtures.insertMember("authz-member-b");
        shopId = fixtures.insertShop(ownerCeoId, "예약 인가 통합 테스트 가게 1");
        long otherShopId = fixtures.insertShop(otherCeoId, "예약 인가 통합 테스트 가게 2");
        slotId = fixtures.insertReservationSlot(shopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        fixtures.insertReservationSlot(otherShopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        pendingReservationId = fixtures.insertReservation(memberId, shopId, reservationDate, RESERVATION_TIME, "PENDING");
        otherShopPendingReservationId = fixtures.insertReservation(memberId, otherShopId, reservationDate, RESERVATION_TIME, "PENDING");
        confirmedReservationId = fixtures.insertReservation(confirmedMemberId, shopId, reservationDate, RESERVATION_TIME, "CONFIRMED");
        otherShopConfirmedReservationId = fixtures.insertReservation(confirmedMemberId, otherShopId, reservationDate, RESERVATION_TIME, "CONFIRMED");
    }

    @Test
    @DisplayName("R10 다른 매장 점주가 남의 매장 예약을 승인하면 403 SHOP_ACCESS_DENIED이고 예약은 PENDING 그대로다")
    void otherShopOwnerCannotConfirm() throws Exception {
        confirm(tokens.ceo(otherCeoId), pendingReservationId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertReservation(pendingReservationId, "PENDING");
    }

    @Test
    @DisplayName("R11 자기 매장 경로로 남의 매장 예약을 승인하면 존재를 숨기는 404 RESERVATION_NOT_FOUND이고 그 예약은 PENDING 그대로다")
    void confirmingReservationOfOtherShopIsHiddenAsNotFound() throws Exception {
        confirm(tokens.ceo(ownerCeoId), otherShopPendingReservationId)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_NOT_FOUND"));

        assertReservation(otherShopPendingReservationId, "PENDING");
    }

    @Test
    @DisplayName("R12 매장 점주가 자기 매장 예약을 승인하면 200이고 CONFIRMED로 바뀌며 슬롯 예약 수는 그대로다")
    void ownerConfirmsReservation() throws Exception {
        confirm(tokens.ceo(ownerCeoId), pendingReservationId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CONFIRMED"));

        assertReservation(pendingReservationId, "CONFIRMED");
        assertReservedCount(slotId, 1);
    }

    @Test
    @DisplayName("R13 이미 승인한 예약을 다시 승인하면 400 RESERVATION_INVALID_STATUS이고 CONFIRMED 그대로다")
    void reconfirmingIsInvalidStatus() throws Exception {
        confirm(tokens.ceo(ownerCeoId), confirmedReservationId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_INVALID_STATUS"));

        assertReservation(confirmedReservationId, "CONFIRMED");
    }

    @Test
    @DisplayName("R14 다른 매장 점주가 남의 매장 예약을 방문 완료하면 403 SHOP_ACCESS_DENIED이고 예약은 CONFIRMED 그대로다")
    void otherShopOwnerCannotComplete() throws Exception {
        complete(tokens.ceo(otherCeoId), confirmedReservationId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertReservation(confirmedReservationId, "CONFIRMED");
    }

    @Test
    @DisplayName("R15 자기 매장 경로로 남의 매장 예약을 방문 완료하면 존재를 숨기는 404 RESERVATION_NOT_FOUND이고 그 예약은 CONFIRMED 그대로다")
    void completingReservationOfOtherShopIsHiddenAsNotFound() throws Exception {
        complete(tokens.ceo(ownerCeoId), otherShopConfirmedReservationId)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_NOT_FOUND"));

        assertReservation(otherShopConfirmedReservationId, "CONFIRMED");
    }

    @Test
    @DisplayName("R16 매장 점주가 자기 매장의 승인된 예약을 방문 완료하면 200이고 COMPLETED로 바뀐다")
    void ownerCompletesReservation() throws Exception {
        complete(tokens.ceo(ownerCeoId), confirmedReservationId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"));

        assertReservation(confirmedReservationId, "COMPLETED");
    }

    @Test
    @DisplayName("R17 승인 전 예약을 방문 완료하면 400 RESERVATION_INVALID_STATUS이고 PENDING 그대로다")
    void completingPendingReservationIsInvalidStatus() throws Exception {
        complete(tokens.ceo(ownerCeoId), pendingReservationId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_INVALID_STATUS"));

        assertReservation(pendingReservationId, "PENDING");
    }

    private ResultActions confirm(String token, long targetReservationId) throws Exception {
        return mockMvc.perform(patch(CONFIRM_PATH, shopId, targetReservationId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions complete(String token, long targetReservationId) throws Exception {
        return mockMvc.perform(patch(COMPLETE_PATH, shopId, targetReservationId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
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
