package com.tastyhouse.webapi.integration.reservation;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

import com.tastyhouse.application.reservation.port.in.ReservationCreateCommand;
import com.tastyhouse.application.reservation.port.in.ReservationCreateUseCase;
import com.tastyhouse.application.shared.error.ErrorResponses;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

class ReservationCapacityConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final LocalTime SLOT_TIME = LocalTime.of(13, 0);
    private static final LocalTime OTHER_SLOT_TIME = LocalTime.of(14, 0);
    private static final List<LocalTime> SAME_DAY_SLOT_TIMES = List.of(
        LocalTime.of(13, 0), LocalTime.of(13, 30), LocalTime.of(14, 0), LocalTime.of(14, 30), LocalTime.of(15, 0));
    private static final List<String> BLOCKING_STATUSES = List.of("PENDING", "CONFIRMED", "COMPLETED");
    private static final List<String> NON_BLOCKING_STATUSES = List.of("CANCELED", "REJECTED");
    private static final int SLOT_CAPACITY = 10;
    private static final int PARTY_SIZE = 2;
    private static final long TIMEOUT_SECONDS = 20;

    @Autowired
    private ReservationCreateUseCase reservationCreateUseCase;

    private final LocalDate reservationDate = LocalDate.now(KST).plusDays(7);

    private long shopId;

    @BeforeEach
    void seedReservableShop() {
        shopId = fixtures.insertShop("예약 정원 동시성 통합 테스트 가게");
        fixtures.insertShopOrderMethod(shopId, "RESERVATION");
    }

    @Test
    @DisplayName("B1 남은 자리가 1인 슬롯에 5명이 동시에 예약하면 1건만 성공하고 나머지 4건은 RESERVATION_SLOT_FULL이며 슬롯은 정원에서 멈춘다")
    void lastSeatIsTakenOnce() throws Exception {
        long slotId = fixtures.insertReservationSlot(shopId, reservationDate, SLOT_TIME, SLOT_CAPACITY, SLOT_CAPACITY - 1);
        List<ReservationCreateCommand> commands = commandsForNewMembers(5, "b1-member-");

        List<Outcome> outcomes = reserveConcurrently(commands);

        assertThat(outcomes).hasSize(5);
        List<Long> reservationIds = successIds(outcomes);
        assertThat(reservationIds).hasSize(1);
        assertFailuresAre(outcomes, 4, "RESERVATION_SLOT_FULL", 409);
        assertThat(pendingOrConfirmedCount(SLOT_TIME)).isEqualTo(1);
        assertThat(reservedCount(slotId)).isEqualTo(SLOT_CAPACITY);
    }

    @Test
    @DisplayName("B2 남은 자리가 3인 슬롯에 3명이 동시에 예약하면 충돌이 재시도로 흡수돼 3건 모두 성공하고 슬롯은 정원이 된다")
    void conflictsAreAbsorbedByRetry() throws Exception {
        long slotId = fixtures.insertReservationSlot(shopId, reservationDate, SLOT_TIME, SLOT_CAPACITY, SLOT_CAPACITY - 3);
        List<ReservationCreateCommand> commands = commandsForNewMembers(3, "b2-member-");

        List<Outcome> outcomes = reserveConcurrently(commands);

        assertThat(outcomes)
            .allSatisfy(outcome -> assertThat(outcome.failure()).as("실패 예외: %s", outcome.failure()).isNull());
        assertThat(successIds(outcomes)).hasSize(3).doesNotHaveDuplicates();
        assertThat(pendingOrConfirmedCount(SLOT_TIME)).isEqualTo(3);
        assertThat(reservedCount(slotId)).isEqualTo(SLOT_CAPACITY);
    }

    @Test
    @DisplayName("B3 같은 회원이 같은 가게·같은 날 다른 시각에 두 번째 예약을 하면 409 DUPLICATE_RESERVATION이고 그 날 예약은 1행이다")
    void sameDaySecondReservationIsDuplicate() {
        long memberId = fixtures.insertMember("b3-member");

        Long firstId = reservationCreateUseCase.createReservation(command(memberId, reservationDate, SLOT_TIME));
        Throwable second = catchThrowable(() ->
            reservationCreateUseCase.createReservation(command(memberId, reservationDate, OTHER_SLOT_TIME)));

        assertThat(firstId).isNotNull();
        assertErrorCode(second, "DUPLICATE_RESERVATION", 409);
        assertThat(memberReservationCount(memberId, reservationDate)).isEqualTo(1);
    }

    @Test
    @DisplayName("B3 대조 같은 회원이 다른 날에 예약하면 성공하고 날짜마다 예약이 1행씩 남는다")
    void otherDayReservationIsAllowed() {
        long memberId = fixtures.insertMember("b3-control-member");
        LocalDate nextDate = reservationDate.plusDays(1);

        Long firstId = reservationCreateUseCase.createReservation(command(memberId, reservationDate, SLOT_TIME));
        Long secondId = reservationCreateUseCase.createReservation(command(memberId, nextDate, OTHER_SLOT_TIME));

        assertThat(firstId).isNotNull();
        assertThat(secondId).isNotNull().isNotEqualTo(firstId);
        assertThat(memberReservationCount(memberId, reservationDate)).isEqualTo(1);
        assertThat(memberReservationCount(memberId, nextDate)).isEqualTo(1);
    }

    @Test
    @DisplayName("B4 같은 회원이 같은 가게·같은 날 서로 다른 시각 5개에 동시에 예약하면 1건만 성공하고 나머지 4건은 409 DUPLICATE_RESERVATION이며 패자의 슬롯 차감은 롤백된다")
    void concurrentSameDayDifferentTimesAreDeduplicated() throws Exception {
        long memberId = fixtures.insertMember("b4-member");
        List<Long> slotIds = new ArrayList<>();
        List<ReservationCreateCommand> commands = new ArrayList<>();
        for (LocalTime time : SAME_DAY_SLOT_TIMES) {
            slotIds.add(fixtures.insertReservationSlot(shopId, reservationDate, time, SLOT_CAPACITY, 0));
            commands.add(command(memberId, reservationDate, time));
        }

        List<Outcome> outcomes = reserveConcurrently(commands);

        assertThat(outcomes).hasSize(5);
        assertThat(successIds(outcomes)).hasSize(1);
        assertFailuresAre(outcomes, 4, "DUPLICATE_RESERVATION", 409);
        assertThat(memberReservationCount(memberId, reservationDate)).isEqualTo(1);
        assertThat(slotIds.stream().mapToInt(this::reservedCount).sum()).isEqualTo(1);
    }

    @Test
    @DisplayName("B5 같은 회원이 같은 시각으로 3번 동시에 예약하면 1건만 성공하고 나머지 2건은 409 DUPLICATE_RESERVATION이며 슬롯은 1자리만 줄어든다")
    void concurrentSameTimeRequestsAreDeduplicated() throws Exception {
        long memberId = fixtures.insertMember("b5-member");
        long slotId = fixtures.insertReservationSlot(shopId, reservationDate, SLOT_TIME, SLOT_CAPACITY, 0);
        List<ReservationCreateCommand> commands = List.of(
            command(memberId, reservationDate, SLOT_TIME),
            command(memberId, reservationDate, SLOT_TIME),
            command(memberId, reservationDate, SLOT_TIME));

        List<Outcome> outcomes = reserveConcurrently(commands);

        assertThat(successIds(outcomes)).hasSize(1);
        assertFailuresAre(outcomes, 2, "DUPLICATE_RESERVATION", 409);
        assertThat(memberReservationCount(memberId, reservationDate)).isEqualTo(1);
        assertThat(reservedCount(slotId)).isEqualTo(1);
    }

    @Test
    @DisplayName("B6 같은 날 취소·거절된 예약이 있어도 같은 회원은 그 날 새로 예약할 수 있고 살아 있는 예약은 1행이다")
    void canceledAndRejectedReservationsDoNotBlock() {
        long memberId = fixtures.insertMember("b6-member");
        fixtures.insertReservation(memberId, shopId, reservationDate, SLOT_TIME, "CANCELED");
        fixtures.insertReservation(memberId, shopId, reservationDate, OTHER_SLOT_TIME, "REJECTED");

        Long reservationId = reservationCreateUseCase.createReservation(
            command(memberId, reservationDate, LocalTime.of(15, 0)));

        assertThat(reservationId).isNotNull();
        assertThat(memberReservationCount(memberId, reservationDate)).isEqualTo(3);
        assertThat(memberBlockingReservationCount(memberId, reservationDate)).isEqualTo(1);
    }

    @Test
    @DisplayName("B7 DB UNIQUE는 같은 회원·가게·날짜에 살아 있는 예약 두 번째 행만 거부하고 취소·거절 행은 몇 개든 허용한다")
    void uniqueConstraintBlocksOnlyBlockingStatuses() {
        long memberId = fixtures.insertMember("b7-member");
        fixtures.insertReservation(memberId, shopId, reservationDate, SLOT_TIME, "PENDING");

        for (String status : BLOCKING_STATUSES) {
            assertThatThrownBy(() ->
                fixtures.insertReservation(memberId, shopId, reservationDate, OTHER_SLOT_TIME, status))
                .as("살아 있는 상태 %s의 두 번째 행은 거부돼야 한다", status)
                .isInstanceOf(DuplicateKeyException.class);
        }
        for (String status : NON_BLOCKING_STATUSES) {
            assertThat(fixtures.insertReservation(memberId, shopId, reservationDate, OTHER_SLOT_TIME, status))
                .as("살아 있지 않은 상태 %s의 행은 허용돼야 한다", status)
                .isPositive();
        }

        long canceledOnlyMemberId = fixtures.insertMember("b7-canceled-member");
        fixtures.insertReservation(canceledOnlyMemberId, shopId, reservationDate, SLOT_TIME, "CANCELED");
        fixtures.insertReservation(canceledOnlyMemberId, shopId, reservationDate, OTHER_SLOT_TIME, "CANCELED");

        assertThat(memberReservationCount(memberId, reservationDate)).isEqualTo(3);
        assertThat(memberReservationCount(canceledOnlyMemberId, reservationDate)).isEqualTo(2);
    }

    private List<ReservationCreateCommand> commandsForNewMembers(int count, String usernamePrefix) {
        List<ReservationCreateCommand> commands = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long memberId = fixtures.insertMember(usernamePrefix + i);
            commands.add(command(memberId, reservationDate, SLOT_TIME));
        }
        return commands;
    }

    private ReservationCreateCommand command(long memberId, LocalDate date, LocalTime time) {
        return new ReservationCreateCommand(memberId, shopId, date, time, PARTY_SIZE, null, true);
    }

    private List<Outcome> reserveConcurrently(List<ReservationCreateCommand> commands) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(commands.size());
        try {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (ReservationCreateCommand command : commands) {
                futures.add(executor.submit(captureOutcome(start, command)));
            }
            start.countDown();
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> future : futures) {
                outcomes.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }

    private Callable<Outcome> captureOutcome(CountDownLatch start, ReservationCreateCommand command) {
        return () -> {
            start.await();
            try {
                return new Outcome(reservationCreateUseCase.createReservation(command), null);
            } catch (RuntimeException e) {
                return new Outcome(null, e);
            }
        };
    }

    private List<Long> successIds(List<Outcome> outcomes) {
        return outcomes.stream()
            .filter(outcome -> outcome.failure() == null)
            .map(Outcome::reservationId)
            .toList();
    }

    private void assertFailuresAre(List<Outcome> outcomes, int expectedCount, String expectedCode, int expectedStatus) {
        List<RuntimeException> failures = outcomes.stream()
            .map(Outcome::failure)
            .filter(failure -> failure != null)
            .toList();
        assertThat(failures).hasSize(expectedCount);
        assertThat(failures).allSatisfy(failure -> assertErrorCode(failure, expectedCode, expectedStatus));
    }

    private void assertErrorCode(Throwable failure, String expectedCode, int expectedStatus) {
        assertThat(failure).as("예외가 발생해야 한다").isNotNull();
        assertThat(ErrorResponses.resolve(failure))
            .as("실패 예외: %s", failure)
            .hasValueSatisfying(error -> {
                assertThat(error.code()).isEqualTo(expectedCode);
                assertThat(error.status()).isEqualTo(expectedStatus);
            });
    }

    private int pendingOrConfirmedCount(LocalTime time) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM RESERVATION WHERE shop_id = ? AND reservation_date = ? AND reservation_time = ? "
                + "AND status IN ('PENDING', 'CONFIRMED')",
            Integer.class, shopId, reservationDate, time);
        return count;
    }

    private int memberReservationCount(long memberId, LocalDate date) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM RESERVATION WHERE member_id = ? AND shop_id = ? AND reservation_date = ?",
            Integer.class, memberId, shopId, date);
        return count;
    }

    private int memberBlockingReservationCount(long memberId, LocalDate date) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM RESERVATION WHERE member_id = ? AND shop_id = ? AND reservation_date = ? "
                + "AND status IN ('PENDING', 'CONFIRMED', 'COMPLETED')",
            Integer.class, memberId, shopId, date);
        return count;
    }

    private int reservedCount(long slotId) {
        Integer count = jdbc.queryForObject(
            "SELECT reserved_count FROM RESERVATION_SLOT WHERE id = ?", Integer.class, slotId);
        return count;
    }

    private record Outcome(Long reservationId, RuntimeException failure) {
    }
}
