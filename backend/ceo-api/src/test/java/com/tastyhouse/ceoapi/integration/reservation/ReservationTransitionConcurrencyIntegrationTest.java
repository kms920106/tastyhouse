package com.tastyhouse.ceoapi.integration.reservation;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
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

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class ReservationTransitionConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final String CONFIRM_PATH = "/api/shops/v1/{id}/reservations/{reservationId}/confirm";
    private static final String REJECT_PATH = "/api/shops/v1/{id}/reservations/{reservationId}/reject";
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);
    private static final int SLOT_CAPACITY = 3;
    private static final int RESERVED_COUNT = 1;
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private final LocalDate reservationDate = LocalDate.now().plusDays(7);

    private long ceoId;
    private long shopId;
    private long slotId;
    private long reservationId;

    @BeforeEach
    void seedPendingReservation() {
        ceoId = fixtures.insertCeo("race-ceo");
        long memberId = fixtures.insertMember("race-member");
        shopId = fixtures.insertShop(ceoId, "예약 전이 경합 통합 테스트 가게");
        slotId = fixtures.insertReservationSlot(shopId, reservationDate, RESERVATION_TIME, SLOT_CAPACITY, RESERVED_COUNT);
        reservationId = fixtures.insertPendingReservation(memberId, shopId, reservationDate, RESERVATION_TIME);
    }

    @Test
    @DisplayName("C-R1 소유 점주가 PENDING 예약에 확정과 거절을 동시에 보내면 200 1건과 400 RESERVATION_INVALID_STATUS 1건이고, 최종 CONFIRMED면 슬롯 예약 수 그대로·REJECTED면 1 감소로 상태와 슬롯이 어긋나지 않는다")
    void concurrentConfirmAndRejectLeaveConsistentState() throws Exception {
        List<MockHttpServletResponse> responses = sendConcurrently(List.of(CONFIRM_PATH, REJECT_PATH));

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 400);
        MockHttpServletResponse loser = responses.stream().filter(response -> response.getStatus() == 400).findFirst().orElseThrow();
        assertThat(loser.getContentAsString()).contains("\"errorCode\":\"RESERVATION_INVALID_STATUS\"");

        String finalStatus = reservationStatus();
        assertThat(finalStatus).isIn("CONFIRMED", "REJECTED");
        int expectedReservedCount = finalStatus.equals("CONFIRMED") ? RESERVED_COUNT : RESERVED_COUNT - 1;
        assertThat(reservedCount()).isEqualTo(expectedReservedCount);
    }

    @Test
    @DisplayName("C-R2 회원 취소 대역(ReservationReleaseService#cancelByMember: 예약 FOR UPDATE → CANCELED → 슬롯 반납)이 예약 행을 쥐고 미커밋인 사이 점주 확정 요청이 예약 잠금 조회에서 대기(INNODB_TRX LOCK WAIT 관측)했다가 대역 커밋 뒤 400 RESERVATION_INVALID_STATUS이고 예약 CANCELED·슬롯 예약 수 1 감소다")
    void confirmWaitingOnMemberCancelLockIsRejected() throws Exception {
        MockHttpServletResponse response = confirmWhileMemberCancelHoldsLock();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"RESERVATION_INVALID_STATUS\"");
        assertThat(reservationStatus()).isEqualTo("CANCELED");
        assertThat(reservedCount()).isEqualTo(RESERVED_COUNT - 1);
    }

    private List<MockHttpServletResponse> sendConcurrently(List<String> paths) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(paths.size());
        try {
            List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
            for (String path : paths) {
                futures.add(executor.submit(() -> {
                    start.await();
                    return send(path);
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

    private MockHttpServletResponse confirmWhileMemberCancelHoldsLock() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection member = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean committed = false;
        try (Connection root = openRootConnection()) {
            member.setAutoCommit(false);
            lockReservation(member);
            cancelReservationAndReleaseSlot(member);

            pending = executor.submit(() -> send(CONFIRM_PATH));
            LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            member.commit();
            committed = true;

            return pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!committed) {
                rollbackQuietly(member);
            }
            member.close();
            awaitRequestQuietly(pending);
            executor.shutdownNow();
        }
    }

    private void lockReservation(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT id FROM RESERVATION WHERE id = ? FOR UPDATE")) {
            statement.setLong(1, reservationId);
            try (ResultSet locked = statement.executeQuery()) {
                assertThat(locked.next()).isTrue();
            }
        }
    }

    private void cancelReservationAndReleaseSlot(Connection connection) throws SQLException {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        try (PreparedStatement reservation = connection.prepareStatement(
                 "UPDATE RESERVATION SET status = 'CANCELED', updated_at = ? WHERE id = ? AND status = 'PENDING'");
             PreparedStatement slot = connection.prepareStatement(
                 "UPDATE RESERVATION_SLOT SET reserved_count = reserved_count - 1, version = version + 1, updated_at = ? WHERE id = ?")) {
            reservation.setTimestamp(1, now);
            reservation.setLong(2, reservationId);
            assertThat(reservation.executeUpdate()).isEqualTo(1);
            slot.setTimestamp(1, now);
            slot.setLong(2, slotId);
            assertThat(slot.executeUpdate()).isEqualTo(1);
        }
    }

    private MockHttpServletResponse send(String path) throws Exception {
        return mockMvc.perform(patch(path, shopId, reservationId)
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(ceoId))))
            .andReturn()
            .getResponse();
    }

    private String reservationStatus() {
        return jdbc.queryForObject("SELECT status FROM RESERVATION WHERE id = ?", String.class, reservationId);
    }

    private int reservedCount() {
        Integer count = jdbc.queryForObject("SELECT reserved_count FROM RESERVATION_SLOT WHERE id = ?", Integer.class, slotId);
        return count;
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            return;
        }
    }

    private static void awaitRequestQuietly(Future<?> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            return;
        }
    }
}
