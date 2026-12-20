package com.tastyhouse.infrastructure.jpa.payment.persistence;

import java.time.LocalDateTime;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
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

import com.tastyhouse.domain.payment.model.Payment;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentSavePort;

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
@Import(PaymentPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PaymentCancelClaimIntegrationTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 12, 0, 0);
    private static final LocalDateTime CLAIMED_UNTIL = NOW.plusMinutes(2);

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private PaymentLoadPort paymentLoadPort;

    @Autowired
    private PaymentSavePort paymentSavePort;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM PAYMENT WHERE id > 0");
    }

    @Test
    @DisplayName("선점: 리스가 비어 있는 완료 결제는 선점에 성공하고 리스 만료 시각을 저장한다")
    void saveCancelClaimIfFree_claimsWhenNoLease() {
        long paymentId = insertPayment(501L, "COMPLETED");

        assertThat(claim(paymentId, NOW, CLAIMED_UNTIL)).isTrue();
        assertThat(claimedUntil(paymentId)).isEqualTo(CLAIMED_UNTIL);
    }

    @Test
    @DisplayName("선점: 리스가 만료됐으면(만료 시각이 지금 이하) 새로 선점하고 만료 시각을 덮어쓴다")
    void saveCancelClaimIfFree_claimsWhenLeaseExpired() {
        long paymentId = insertPayment(502L, "COMPLETED");
        setClaimedUntil(paymentId, NOW);

        assertThat(claim(paymentId, NOW, CLAIMED_UNTIL)).isTrue();
        assertThat(claimedUntil(paymentId)).isEqualTo(CLAIMED_UNTIL);
    }

    @Test
    @DisplayName("선점: 리스가 아직 유효하면 선점에 실패하고 기존 만료 시각을 그대로 둔다")
    void saveCancelClaimIfFree_failsWhenLeaseActive() {
        long paymentId = insertPayment(503L, "COMPLETED");
        LocalDateTime held = NOW.plusSeconds(1);
        setClaimedUntil(paymentId, held);

        assertThat(claim(paymentId, NOW, CLAIMED_UNTIL)).isFalse();
        assertThat(claimedUntil(paymentId)).isEqualTo(held);
    }

    @Test
    @DisplayName("선점: 같은 결제를 두 요청이 연달아 선점하면 먼저 온 한 쪽만 성공한다")
    void saveCancelClaimIfFree_secondClaimFails() {
        long paymentId = insertPayment(504L, "COMPLETED");

        assertThat(claim(paymentId, NOW, CLAIMED_UNTIL)).isTrue();
        assertThat(claim(paymentId, NOW.plusSeconds(1), CLAIMED_UNTIL.plusSeconds(1))).isFalse();
    }

    @Test
    @DisplayName("선점: 완료(COMPLETED)가 아닌 결제는 리스가 비어 있어도 선점하지 않는다")
    void saveCancelClaimIfFree_failsWhenNotCompleted() {
        for (String status : new String[] {"PENDING", "CANCELLED", "FAILED"}) {
            long paymentId = insertPayment(510L + status.length(), status);

            assertThat(claim(paymentId, NOW, CLAIMED_UNTIL)).as(status).isFalse();
            assertThat(claimedUntil(paymentId)).as(status).isNull();
        }
    }

    @Test
    @DisplayName("해제: 자기가 쓴 만료 시각과 같을 때만 리스를 지우고, 다른 요청이 새로 잡은 리스는 지우지 않는다")
    void expireCancelClaimIfMatches_releasesOnlyOwnLease() {
        long paymentId = insertPayment(521L, "COMPLETED");
        LocalDateTime others = CLAIMED_UNTIL.plusMinutes(1);
        setClaimedUntil(paymentId, others);

        release(paymentId, CLAIMED_UNTIL);
        assertThat(claimedUntil(paymentId)).isEqualTo(others);

        release(paymentId, others);
        assertThat(claimedUntil(paymentId)).isNull();
    }

    @Test
    @DisplayName("같은 트랜잭션에서 결제를 읽은 뒤 리스를 잡고 결제를 저장해도, 엔티티 저장이 리스 컬럼을 옛 값으로 덮지 않는다")
    void entitySaveKeepsCancelClaim() {
        long paymentId = insertPayment(531L, "COMPLETED");
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        tx.executeWithoutResult(status -> {
            Payment payment = paymentLoadPort.findByIdForUpdate(PaymentId.of(paymentId)).orElseThrow();
            paymentSavePort.saveCancelClaimIfFree(PaymentId.of(paymentId), NOW, CLAIMED_UNTIL);
            paymentSavePort.save(payment);
        });

        assertThat(claimedUntil(paymentId)).isEqualTo(CLAIMED_UNTIL);
    }

    private boolean claim(long paymentId, LocalDateTime now, LocalDateTime claimedUntil) {
        Boolean claimed = new TransactionTemplate(transactionManager).execute(status ->
            paymentSavePort.saveCancelClaimIfFree(PaymentId.of(paymentId), now, claimedUntil)
        );
        return Boolean.TRUE.equals(claimed);
    }

    private void release(long paymentId, LocalDateTime claimedUntil) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status ->
            paymentSavePort.expireCancelClaimIfMatches(PaymentId.of(paymentId), claimedUntil)
        );
    }

    private void setClaimedUntil(long paymentId, LocalDateTime claimedUntil) {
        jdbc.update("UPDATE PAYMENT SET cancel_claimed_until = ? WHERE id = ?", claimedUntil, paymentId);
    }

    private LocalDateTime claimedUntil(long paymentId) {
        return jdbc.queryForObject("SELECT cancel_claimed_until FROM PAYMENT WHERE id = ?", LocalDateTime.class, paymentId);
    }

    private long insertPayment(long orderId, String paymentStatus) {
        jdbc.update("""
            INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_provider, pg_tid, pg_order_id, created_at, updated_at)
            VALUES (?, 'CREDIT_CARD', ?, 21000, 'TOSS', ?, ?, ?, ?)
            """, orderId, paymentStatus, "tid-" + orderId, "pg-" + orderId, NOW, NOW);
        return jdbc.queryForObject("SELECT id FROM PAYMENT WHERE order_id = ?", Long.class, orderId);
    }

    @SpringBootConfiguration
    @EnableJpaAuditing
    @EntityScan(basePackageClasses = PaymentJpaEntity.class)
    @EnableJpaRepositories(basePackageClasses = PaymentJpaRepository.class)
    static class PaymentPersistenceTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
