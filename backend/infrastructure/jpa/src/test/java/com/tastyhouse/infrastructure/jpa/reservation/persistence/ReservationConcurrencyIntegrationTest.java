package com.tastyhouse.infrastructure.jpa.reservation.persistence;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.tastyhouse.domain.reservation.model.Reservation;
import com.tastyhouse.domain.reservation.model.ReservationStatus;
import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.application.reservation.port.out.write.ReservationLoadPort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSavePort;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Testcontainers
@DataJpaTest(properties = {
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:${tastyhouse.schema}",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.hibernate.naming.physical-strategy=org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(ReservationPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ReservationConcurrencyIntegrationTest {

    private static final long TIMEOUT_SECONDS = 10;
    private static final LocalDate RESERVATION_DATE = LocalDate.of(2027, 1, 15);
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private ReservationLoadPort reservationLoadPort;

    @Autowired
    private ReservationSavePort reservationSavePort;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx;
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM RESERVATION WHERE id > 0");
        tx = new TransactionTemplate(transactionManager);
        executor = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    @DisplayName("(1) 잠금 조회로 예약을 쥔 트랜잭션이 취소하는 동안 다른 잠금 조회는 기다렸다가 커밋된 CANCELED 상태를 읽는다")
    void lockingLoadWaitsForHolderAndReadsCommittedState() throws Exception {
        long reservationId = insertPendingReservation(101L);
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> holder = executor.submit(() -> tx.executeWithoutResult(status -> {
            Reservation reservation = reservationLoadPort.findByIdForUpdate(ReservationId.of(reservationId)).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
            reservation.cancel();
            reservationSavePort.save(reservation);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        Future<ReservationStatus> waiter = executor.submit(() -> tx.execute(status ->
            reservationLoadPort.findByIdForUpdate(ReservationId.of(reservationId)).orElseThrow().getStatus()));

        Thread.sleep(500);
        assertThat(waiter.isDone()).isFalse();

        release.countDown();
        holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(waiter.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo(ReservationStatus.CANCELED);
    }

    @Test
    @DisplayName("(2) 한 예약 행을 잠근 동안에도 다른 예약 행의 잠금 조회는 기다리지 않는다")
    void lockingDifferentRowsDoesNotBlock() throws Exception {
        long heldId = insertPendingReservation(102L);
        long otherId = insertPendingReservation(103L);
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> holder = executor.submit(() -> tx.executeWithoutResult(status -> {
            reservationLoadPort.findByIdForUpdate(ReservationId.of(heldId)).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        try {
            Future<Boolean> other = executor.submit(() -> tx.execute(status ->
                reservationLoadPort.findByIdForUpdate(ReservationId.of(otherId)).isPresent()));

            assertThat(other.get(5, TimeUnit.SECONDS)).isTrue();
            assertThat(holder.isDone()).isFalse();
        } finally {
            release.countDown();
        }
        holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("(3) 없는 예약 id를 잠금 조회하면 빈 결과를 돌려준다")
    void lockingLoadOfMissingIdReturnsEmpty() {
        Boolean present = tx.execute(status ->
            reservationLoadPort.findByIdForUpdate(ReservationId.of(999_999L)).isPresent());

        assertThat(present).isFalse();
    }

    private long insertPendingReservation(long memberId) {
        jdbc.update("""
            INSERT INTO RESERVATION (member_id, shop_id, reservation_date, reservation_time, party_size, status, created_at, updated_at)
            VALUES (?, 1, ?, ?, 2, 'PENDING', NOW(), NOW())
            """, memberId, RESERVATION_DATE, RESERVATION_TIME);
        return jdbc.queryForObject("SELECT id FROM RESERVATION WHERE member_id = ?", Long.class, memberId);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("래치 대기 시간이 초과됐습니다.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @SpringBootConfiguration
    @EnableJpaAuditing
    @EntityScan(basePackageClasses = ReservationJpaEntity.class)
    @EnableJpaRepositories(basePackageClasses = ReservationJpaRepository.class)
    static class ReservationPersistenceTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
