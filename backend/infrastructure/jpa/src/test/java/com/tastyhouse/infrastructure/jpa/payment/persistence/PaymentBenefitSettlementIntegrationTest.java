package com.tastyhouse.infrastructure.jpa.payment.persistence;

import java.time.LocalDateTime;
import java.util.List;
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
import org.springframework.dao.DataIntegrityViolationException;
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

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementSavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Testcontainers
@DataJpaTest(properties = {
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:${tastyhouse.schema}",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.hibernate.naming.physical-strategy=org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(PaymentBenefitSettlementPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PaymentBenefitSettlementIntegrationTest {

    private static final long TIMEOUT_SECONDS = 10;
    private static final LocalDateTime DUE_AT = LocalDateTime.of(2026, 12, 14, 9, 5);

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private PaymentBenefitSettlementLoadPort loadPort;

    @Autowired
    private PaymentBenefitSettlementSavePort savePort;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate tx;
    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id > 0");
        tx = new TransactionTemplate(transactionManager);
        executor = Executors.newFixedThreadPool(2);
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        executor.shutdownNow();
        assertThat(executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    @DisplayName("새 정산 행은 스냅샷 값과 PENDING으로 저장되고 운영 컬럼은 DB 기본값(횟수 0, 다음 시각 NULL)을 갖는다")
    void register_insertsPendingSnapshotWithDefaultRetryColumns() {
        PaymentBenefitSettlement saved = register(PaymentBenefitSettlement.createCancellation(
            PaymentId.of(1L), MemberId.of(2L), MemberCouponId.of(3L), 500, 300
        ));

        assertThat(saved.getId()).isNotNull();
        assertThat(loadPort.findStatus(PaymentId.of(1L), PaymentBenefitSettlementType.CANCELLATION))
            .contains(PaymentBenefitSettlementStatus.PENDING);
        assertThat(loadPort.findRetryAttemptCount(saved.getId())).isZero();
        assertThat(jdbc.queryForObject("SELECT retry_next_at FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", LocalDateTime.class, saved.getId()))
            .isNull();
        assertThat(jdbc.queryForObject("SELECT member_coupon_id FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", Long.class, saved.getId()))
            .isEqualTo(3L);
    }

    @Test
    @DisplayName("같은 결제·유형의 정산 행을 두 번 넣으면 UNIQUE 제약으로 실패한다")
    void register_rejectsDuplicatePaymentAndType() {
        register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(11L), MemberId.of(2L), 2100));

        assertThatThrownBy(() -> register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(11L), MemberId.of(2L), 2100)))
            .isInstanceOf(DataIntegrityViolationException.class);
        PaymentBenefitSettlement cancellation = register(PaymentBenefitSettlement.createCancellation(
            PaymentId.of(11L), MemberId.of(2L), null, 0, 2100
        ));
        assertThat(cancellation.getId()).isNotNull();
    }

    @Test
    @DisplayName("조건부 재처리 일정 저장은 같은 시도 횟수로 두 번 선점하면 한 번만 성공하고 횟수는 한 번만 오른다")
    void saveRetryScheduleIfDue_claimsOnlyOnce() {
        Long settlementId = register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(21L), MemberId.of(2L), 2100)).getId();
        LocalDateTime nextAt = DUE_AT.plusMinutes(9);

        boolean first = claim(settlementId, 0, nextAt);
        boolean second = claim(settlementId, 0, nextAt);

        assertThat(first).isTrue();
        assertThat(second).isFalse();
        assertThat(loadPort.findRetryAttemptCount(settlementId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT retry_next_at FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", LocalDateTime.class, settlementId))
            .isEqualTo(nextAt);
    }

    @Test
    @DisplayName("다음 재처리 시각이 dueAt 이후이거나 이미 정산된 행은 선점하지 않는다")
    void saveRetryScheduleIfDue_skipsDeferredOrSettledRows() {
        Long deferred = register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(31L), MemberId.of(2L), 2100)).getId();
        Long completed = register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(32L), MemberId.of(2L), 2100)).getId();
        jdbc.update("UPDATE PAYMENT_BENEFIT_SETTLEMENT SET retry_next_at = ? WHERE id = ?", DUE_AT.plusSeconds(1), deferred);
        jdbc.update("UPDATE PAYMENT_BENEFIT_SETTLEMENT SET status = 'COMPLETED' WHERE id = ?", completed);

        assertThat(claim(deferred, 0, DUE_AT.plusMinutes(9))).isFalse();
        assertThat(claim(completed, 0, DUE_AT.plusMinutes(9))).isFalse();
    }

    @Test
    @DisplayName("재처리 대상은 생성 기준 시각 이전이고 차례가 된 PENDING 행만 생성 순으로 고른다")
    void findAllRetryDue_selectsDuePendingRows() {
        Long old = register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(41L), MemberId.of(2L), 100)).getId();
        Long deferred = register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(42L), MemberId.of(2L), 100)).getId();
        Long settled = register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(43L), MemberId.of(2L), 100)).getId();
        Long fresh = register(PaymentBenefitSettlement.createOnSiteEarn(PaymentId.of(44L), MemberId.of(2L), 100)).getId();
        jdbc.update("UPDATE PAYMENT_BENEFIT_SETTLEMENT SET created_at = ? WHERE id IN (?, ?, ?)", DUE_AT.minusHours(1), old, deferred, settled);
        jdbc.update("UPDATE PAYMENT_BENEFIT_SETTLEMENT SET created_at = ? WHERE id = ?", DUE_AT.minusMinutes(1), fresh);
        jdbc.update("UPDATE PAYMENT_BENEFIT_SETTLEMENT SET retry_next_at = ? WHERE id = ?", DUE_AT.plusMinutes(1), deferred);
        jdbc.update("UPDATE PAYMENT_BENEFIT_SETTLEMENT SET status = 'COMPLETED' WHERE id = ?", settled);

        List<PaymentBenefitSettlement> targets =
            loadPort.findAllRetryDue(PaymentBenefitSettlementStatus.PENDING, DUE_AT.minusMinutes(5), DUE_AT, 100);

        assertThat(targets).extracting(PaymentBenefitSettlement::getId).containsExactly(old);
    }

    @Test
    @DisplayName("같은 트랜잭션에서 잠금 조회 → 재처리 일정 저장 → 완료 저장을 해도 엔티티 저장이 운영 컬럼을 옛 값으로 덮지 않는다")
    void entitySaveKeepsRetryColumns() {
        PaymentId paymentId = PaymentId.of(51L);
        Long settlementId = register(PaymentBenefitSettlement.createOnSiteEarn(paymentId, MemberId.of(2L), 2100)).getId();
        LocalDateTime nextAt = DUE_AT.plusMinutes(9);

        tx.executeWithoutResult(status -> {
            PaymentBenefitSettlement settlement = loadPort
                .findByPaymentIdAndTypeForUpdate(paymentId, PaymentBenefitSettlementType.ON_SITE_EARN).orElseThrow();
            savePort.saveRetryScheduleIfDue(settlementId, 0, DUE_AT, nextAt);
            settlement.complete(DUE_AT);
            savePort.save(settlement);
        });

        assertThat(loadPort.findRetryAttemptCount(settlementId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT retry_next_at FROM PAYMENT_BENEFIT_SETTLEMENT WHERE id = ?", LocalDateTime.class, settlementId))
            .isEqualTo(nextAt);
        assertThat(loadPort.findStatus(paymentId, PaymentBenefitSettlementType.ON_SITE_EARN))
            .contains(PaymentBenefitSettlementStatus.COMPLETED);
    }

    @Test
    @DisplayName("한 쪽이 정산 행을 잠금 조회로 쥔 동안 다른 쪽의 잠금 조회는 기다렸다가 완료된 상태를 읽는다")
    void lockedLoadWaitsForHolder() throws Exception {
        PaymentId paymentId = PaymentId.of(61L);
        register(PaymentBenefitSettlement.createCancellation(paymentId, MemberId.of(2L), null, 500, 0));
        CountDownLatch acquired = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        Future<?> holder = executor.submit(() -> tx.executeWithoutResult(status -> {
            PaymentBenefitSettlement settlement = loadPort
                .findByPaymentIdAndTypeForUpdate(paymentId, PaymentBenefitSettlementType.CANCELLATION).orElseThrow();
            acquired.countDown();
            awaitQuietly(release);
            settlement.complete(DUE_AT);
            savePort.save(settlement);
        }));
        assertThat(acquired.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();

        Future<PaymentBenefitSettlementStatus> waiter = executor.submit(() -> tx.execute(status -> loadPort
            .findByPaymentIdAndTypeForUpdate(paymentId, PaymentBenefitSettlementType.CANCELLATION).orElseThrow().getStatus()));

        try {
            Thread.sleep(500);
            assertThat(waiter.isDone()).isFalse();
        } finally {
            release.countDown();
        }
        holder.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(waiter.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo(PaymentBenefitSettlementStatus.COMPLETED);
    }

    private PaymentBenefitSettlement register(PaymentBenefitSettlement settlement) {
        return tx.execute(status -> savePort.save(settlement));
    }

    private boolean claim(Long settlementId, int expectedAttemptCount, LocalDateTime nextAttemptAt) {
        Boolean claimed = tx.execute(status ->
            savePort.saveRetryScheduleIfDue(settlementId, expectedAttemptCount, DUE_AT, nextAttemptAt)
        );
        return Boolean.TRUE.equals(claimed);
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @SpringBootConfiguration
    @EnableJpaAuditing
    @EntityScan(basePackageClasses = PaymentBenefitSettlementJpaEntity.class)
    @EnableJpaRepositories(basePackageClasses = PaymentBenefitSettlementJpaRepository.class)
    static class PaymentBenefitSettlementPersistenceTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
