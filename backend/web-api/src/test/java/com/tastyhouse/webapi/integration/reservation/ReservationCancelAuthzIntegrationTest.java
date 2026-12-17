package com.tastyhouse.webapi.integration.reservation;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReservationCancelAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String CANCEL_PATH = "/api/reservations/v1/{id}/cancel";
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);
    private static final int SLOT_CAPACITY = 10;

    private final LocalDate reservationDate = LocalDate.now().plusDays(7);

    private long ownerId;
    private long otherMemberId;
    private long slotId;
    private long reservationId;

    @BeforeEach
    void seedReservation() {
        ownerId = fixtures.insertMember("authz-member-a");
        otherMemberId = fixtures.insertMember("authz-member-b");
        long shopId = fixtures.insertShop("예약 인가 통합 테스트 가게");
        slotId = fixtures.insertReservationSlot(shopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        reservationId = fixtures.insertPendingReservation(ownerId, shopId, reservationDate, RESERVATION_TIME);
    }

    @Test
    @DisplayName("R8 남의 예약을 취소하면 403 RESERVATION_ACCESS_DENIED이고 예약과 슬롯은 그대로다")
    void otherMemberIsDenied() throws Exception {
        cancel(otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("RESERVATION_ACCESS_DENIED"));

        assertReservation(reservationId, "PENDING");
        assertReservedCount(slotId, 1);
    }

    @Test
    @DisplayName("R9 예약자가 자기 예약을 취소하면 200이고 CANCELED로 바뀌며 슬롯을 1건 반납한다")
    void ownerCancelsReservation() throws Exception {
        cancel(ownerId)
            .andExpect(status().isOk());

        assertReservation(reservationId, "CANCELED");
        assertReservedCount(slotId, 0);
    }

    private ResultActions cancel(long memberId) throws Exception {
        return mockMvc.perform(patch(CANCEL_PATH, reservationId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId))));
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
