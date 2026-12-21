package com.tastyhouse.webapi.integration.reservation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class ReservationTransitionConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final String CANCEL_PATH = "/api/reservations/v1/{id}/cancel";
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);
    private static final int SLOT_CAPACITY = 2;
    private static final int RESERVED_COUNT = 1;
    private static final int CONCURRENT_REQUESTS = 2;
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;

    private final LocalDate reservationDate = LocalDate.now().plusDays(7);

    private long ownerId;
    private long slotId;
    private long reservationId;

    @BeforeEach
    void seedPendingReservation() {
        ownerId = fixtures.insertMember("race-cancel-member");
        long shopId = fixtures.insertShop("예약 취소 경합 통합 테스트 가게");
        slotId = fixtures.insertReservationSlot(shopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, RESERVED_COUNT);
        reservationId = fixtures.insertPendingReservation(ownerId, shopId, reservationDate, RESERVATION_TIME);
    }

    @Test
    @DisplayName("W-R1 예약자가 PENDING 예약 취소를 동시에 2번 보내면 200 1건과 409 RESERVATION_ALREADY_CANCELED 1건이고 예약 CANCELED·슬롯은 1회만 반납돼 예약 수 0이다")
    void concurrentCancelsReleaseSlotOnce() throws Exception {
        List<MockHttpServletResponse> responses = cancelConcurrently();

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 409);
        MockHttpServletResponse loser = responses.stream().filter(response -> response.getStatus() == 409).findFirst().orElseThrow();
        assertThat(loser.getContentAsString()).contains("\"errorCode\":\"RESERVATION_ALREADY_CANCELED\"");
        assertThat(jdbc.queryForObject("SELECT status FROM RESERVATION WHERE id = ?", String.class, reservationId))
            .isEqualTo("CANCELED");
        assertThat(jdbc.queryForObject("SELECT reserved_count FROM RESERVATION_SLOT WHERE id = ?", Integer.class, slotId))
            .isEqualTo(RESERVED_COUNT - 1);
    }

    private List<MockHttpServletResponse> cancelConcurrently() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS);
        try {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return mockMvc.perform(patch(CANCEL_PATH, reservationId)
                            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId))))
                        .andReturn()
                        .getResponse();
                }));
            }
            start.countDown();
            List<MockHttpServletResponse> responses = new ArrayList<>();
            for (Future<MockHttpServletResponse> future : futures) {
                responses.add(future.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            executor.shutdownNow();
        }
    }
}
