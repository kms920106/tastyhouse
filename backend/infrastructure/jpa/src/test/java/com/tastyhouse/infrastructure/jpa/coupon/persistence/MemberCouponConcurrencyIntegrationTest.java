package com.tastyhouse.infrastructure.jpa.coupon.persistence;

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

import com.tastyhouse.domain.coupon.model.MemberCoupon;
import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.application.coupon.port.out.write.MemberCouponLoadPort;
import com.tastyhouse.application.coupon.port.out.write.MemberCouponSavePort;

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
@Import(MemberCouponPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MemberCouponConcurrencyIntegrationTest {

    private static final long TIMEOUT_SECONDS = 10;

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private MemberCouponLoadPort memberCouponLoadPort;

    @Autowired
    private MemberCouponSavePort memberCouponSavePort;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx;
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM MEMBER_COUPON WHERE id > 0");
        tx = new TransactionTemplate(transactionManager);
        executor = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void tearDown() {
        executor.shutdownNow();
    }

    @Test
    @DisplayName("잠금 조회로 회원 쿠폰을 쥔 트랜잭션이 사용 처리하는 동안 다른 잠금 조회는 기다렸다가 사용된 최신 상태를 읽는다")
    void lockingLoadWaitsForHolderAndReadsCommittedState() throws Exception {
        long memberCouponId = insertMemberCoupon(101L, 11L);
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> holder = executor.submit(() -> tx.executeWithoutResult(status -> {
            MemberCoupon coupon = memberCouponLoadPort.findByIdForUpdate(MemberCouponId.of(memberCouponId)).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
            coupon.use();
            memberCouponSavePort.save(coupon);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        Future<Boolean> waiter = executor.submit(() -> tx.execute(status ->
            memberCouponLoadPort.findByIdForUpdate(MemberCouponId.of(memberCouponId)).orElseThrow().isAvailable()));

        Thread.sleep(500);
        assertThat(waiter.isDone()).isFalse();

        release.countDown();
        holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(waiter.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isFalse();
    }

    @Test
    @DisplayName("한 회원 쿠폰 행을 잠근 동안에도 다른 회원 쿠폰 행의 잠금 조회는 기다리지 않는다")
    void lockingDifferentRowsDoesNotBlock() throws Exception {
        long heldId = insertMemberCoupon(102L, 12L);
        long otherId = insertMemberCoupon(103L, 13L);
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> holder = executor.submit(() -> tx.executeWithoutResult(status -> {
            memberCouponLoadPort.findByIdForUpdate(MemberCouponId.of(heldId)).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        try {
            Future<Boolean> other = executor.submit(() -> tx.execute(status ->
                memberCouponLoadPort.findByIdForUpdate(MemberCouponId.of(otherId)).isPresent()));

            assertThat(other.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
            assertThat(holder.isDone()).isFalse();
        } finally {
            release.countDown();
        }
        holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("없는 회원 쿠폰 id를 잠금 조회하면 빈 결과를 돌려준다")
    void lockingLoadOfMissingIdReturnsEmpty() {
        Boolean present = tx.execute(status ->
            memberCouponLoadPort.findByIdForUpdate(MemberCouponId.of(999_999L)).isPresent());

        assertThat(present).isFalse();
    }

    private long insertMemberCoupon(long memberId, long couponId) {
        jdbc.update("""
            INSERT INTO MEMBER_COUPON (member_id, coupon_id, is_used, used_at, expired_at, created_at, updated_at)
            VALUES (?, ?, 0, NULL, DATE_ADD(NOW(), INTERVAL 7 DAY), NOW(), NOW())
            """, memberId, couponId);
        return jdbc.queryForObject(
            "SELECT id FROM MEMBER_COUPON WHERE member_id = ? AND coupon_id = ?", Long.class, memberId, couponId);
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
    @EntityScan(basePackageClasses = MemberCouponJpaEntity.class)
    @EnableJpaRepositories(basePackageClasses = MemberCouponJpaRepository.class)
    static class MemberCouponPersistenceTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
