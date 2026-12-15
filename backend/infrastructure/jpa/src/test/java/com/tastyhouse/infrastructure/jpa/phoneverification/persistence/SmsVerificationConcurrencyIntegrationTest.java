package com.tastyhouse.infrastructure.jpa.phoneverification.persistence;

import java.time.LocalDateTime;
import java.util.Optional;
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

import com.tastyhouse.domain.phoneverification.model.SmsVerification;
import com.tastyhouse.domain.phoneverification.model.SmsVerificationStatus;
import com.tastyhouse.domain.shared.vo.VerificationCode;
import com.tastyhouse.application.phoneverification.port.out.write.SmsVerificationLoadPort;
import com.tastyhouse.application.phoneverification.port.out.write.SmsVerificationSavePort;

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
@Import(SmsVerificationPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class SmsVerificationConcurrencyIntegrationTest {

    private static final long TIMEOUT_SECONDS = 10;
    private static final long NON_BLOCKING_SECONDS = 5;
    private static final String KEY = "01011112222";
    private static final String OTHER_KEY = "01033334444";
    private static final String CODE = "123456";

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private SmsVerificationLoadPort loadPort;

    @Autowired
    private SmsVerificationSavePort savePort;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx;
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM SMS_VERIFICATION WHERE id > 0");
        tx = new TransactionTemplate(transactionManager);
        executor = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        executor.shutdownNow();
        assertThat(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("오답 횟수를 올리는 트랜잭션이 행을 쥔 동안 두 번째 잠금 조회는 기다렸다가 커밋된 최신 횟수를 읽는다")
    void secondLockWaitsAndReadsCommittedFailedAttemptCount() throws Exception {
        insert(KEY, "PENDING", LocalDateTime.now().plusMinutes(5));
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> first = executor.submit(() -> tx.executeWithoutResult(status -> {
            SmsVerification verification = loadPort.findLatestPendingByPhoneNumberForUpdate(KEY, SmsVerificationStatus.PENDING).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
            try {
                verification.verify(VerificationCode.of("000000"), LocalDateTime.now());
            } catch (RuntimeException expected) {
                savePort.save(verification);
            }
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        Future<Integer> second = executor.submit(() -> tx.execute(status ->
            loadPort.findLatestPendingByPhoneNumberForUpdate(KEY, SmsVerificationStatus.PENDING).orElseThrow().getFailedAttemptCount()));

        try {
            Thread.sleep(500);
            assertThat(second.isDone()).isFalse();
        } finally {
            release.countDown();
        }
        first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo(1);
    }

    @Test
    @DisplayName("대기 중에 정답으로 VERIFIED가 된 행은 두 번째 잠금 조회에서 빈 결과다")
    void secondLockReturnsEmptyWhenRowBecameVerified() throws Exception {
        insert(KEY, "PENDING", LocalDateTime.now().plusMinutes(5));
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> first = executor.submit(() -> tx.executeWithoutResult(status -> {
            SmsVerification verification = loadPort.findLatestPendingByPhoneNumberForUpdate(KEY, SmsVerificationStatus.PENDING).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
            verification.verify(VerificationCode.of(CODE), LocalDateTime.now());
            savePort.save(verification);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        Future<Optional<SmsVerification>> second = executor.submit(() -> tx.execute(status ->
            loadPort.findLatestPendingByPhoneNumberForUpdate(KEY, SmsVerificationStatus.PENDING)));

        try {
            Thread.sleep(500);
            assertThat(second.isDone()).isFalse();
        } finally {
            release.countDown();
        }
        first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEmpty();
        assertThat(statusOf(KEY)).isEqualTo("VERIFIED");
    }

    @Test
    @DisplayName("대기 중에 EXPIRED로 바뀐 행은 두 번째 잠금 조회에서 빈 결과다")
    void secondLockReturnsEmptyWhenRowBecameExpired() throws Exception {
        insert(KEY, "PENDING", LocalDateTime.now().plusMinutes(5));
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> first = executor.submit(() -> tx.executeWithoutResult(status -> {
            SmsVerification verification = loadPort.findLatestPendingByPhoneNumberForUpdate(KEY, SmsVerificationStatus.PENDING).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
            savePort.expireAllPendingByPhoneNumber(KEY);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        Future<Optional<SmsVerification>> second = executor.submit(() -> tx.execute(status ->
            loadPort.findLatestPendingByPhoneNumberForUpdate(KEY, SmsVerificationStatus.PENDING)));

        try {
            Thread.sleep(500);
            assertThat(second.isDone()).isFalse();
        } finally {
            release.countDown();
        }
        first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEmpty();
        assertThat(statusOf(KEY)).isEqualTo("EXPIRED");
    }

    @Test
    @DisplayName("한 번호의 행을 잠가도 다른 번호의 잠금 조회는 기다리지 않는다")
    void lockingOneKeyDoesNotBlockAnother() throws Exception {
        insert(KEY, "PENDING", LocalDateTime.now().plusMinutes(5));
        insert(OTHER_KEY, "PENDING", LocalDateTime.now().plusMinutes(5));
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> holder = executor.submit(() -> tx.executeWithoutResult(status -> {
            loadPort.findLatestPendingByPhoneNumberForUpdate(KEY, SmsVerificationStatus.PENDING).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        try {
            Future<SmsVerificationStatus> other = executor.submit(() -> tx.execute(status ->
                loadPort.findLatestPendingByPhoneNumberForUpdate(OTHER_KEY, SmsVerificationStatus.PENDING).orElseThrow().getStatus()));

            assertThat(other.get(NON_BLOCKING_SECONDS, TimeUnit.SECONDS)).isEqualTo(SmsVerificationStatus.PENDING);
        } finally {
            release.countDown();
        }
        holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    }

    private void insert(String key, String status, LocalDateTime expiresAt) {
        jdbc.update("""
            INSERT INTO SMS_VERIFICATION (phone_number, verification_code, status, expires_at, failed_attempt_count, created_at)
            VALUES (?, ?, ?, ?, 0, NOW())
            """, key, CODE, status, expiresAt);
    }

    private String statusOf(String key) {
        return jdbc.queryForObject("SELECT status FROM SMS_VERIFICATION WHERE phone_number = ?", String.class, key);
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
    @EntityScan(basePackageClasses = SmsVerificationJpaEntity.class)
    @EnableJpaRepositories(basePackageClasses = SmsVerificationJpaRepository.class)
    static class SmsVerificationPersistenceTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
