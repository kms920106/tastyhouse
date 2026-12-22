package com.tastyhouse.ceoapi.integration.reservation;

import java.time.LocalDate;
import java.time.LocalTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ReservationListAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String LIST_PATH = "/api/shops/v1/{id}/reservations";
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);
    private static final int SLOT_CAPACITY = 10;

    private final LocalDate reservationDate = LocalDate.now().plusDays(7);

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long reservationId;

    @BeforeEach
    void seedReservations() {
        ownerCeoId = fixtures.insertCeo("list-authz-ceo-a");
        otherCeoId = fixtures.insertCeo("list-authz-ceo-b");
        long memberId = fixtures.insertMember("list-authz-member");
        shopId = fixtures.insertShop(ownerCeoId, "예약 목록 인가 통합 테스트 가게 A");
        long otherShopId = fixtures.insertShop(otherCeoId, "예약 목록 인가 통합 테스트 가게 B");
        fixtures.insertReservationSlot(shopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        fixtures.insertReservationSlot(otherShopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, 1);
        reservationId = fixtures.insertPendingReservation(memberId, shopId, reservationDate, RESERVATION_TIME);
        fixtures.insertPendingReservation(memberId, otherShopId, reservationDate, RESERVATION_TIME);
    }

    @Test
    @DisplayName("L1 점주 B가 가게 A의 예약 목록을 조회하면 403 SHOP_ACCESS_DENIED이고 응답에 예약 데이터가 없다")
    void otherOwnerCannotListReservations() throws Exception {
        list(otherCeoId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"))
            .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("L2 점주 A가 자기 가게 예약 목록을 조회하면 200이고 가게 A 예약만 담긴다(L1의 허용 대조)")
    void ownerListsOnlyOwnShopReservations() throws Exception {
        list(ownerCeoId)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data", hasSize(1)))
            .andExpect(jsonPath("$.data[*].id", contains((int) reservationId)))
            .andExpect(jsonPath("$.data[*].shopId", contains((int) shopId)));
    }

    private ResultActions list(long ceoId) throws Exception {
        return mockMvc.perform(get(LIST_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(ceoId))));
    }
}
