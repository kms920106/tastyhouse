package com.tastyhouse.infrastructure.jpa.order.persistence;

import java.time.LocalDateTime;
import java.util.List;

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
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;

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
@Import(OrderPersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OrderAbandonedTargetIntegrationTest {

    private static final LocalDateTime CUTOFF = LocalDateTime.of(2026, 12, 14, 9, 0);
    private static final LocalDateTime OLD = CUTOFF.minusMinutes(30);

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private OrderLoadPort orderLoadPort;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM PAYMENT WHERE id > 0");
        jdbc.update("DELETE FROM ORDERS WHERE id > 0");
    }

    @Test
    @DisplayName("결제 없음·승인 시도 없는 온라인 대기·실패 결제의 오래된 PENDING 주문만 고르고, 승인 시도·현장결제·완료·취소 결제는 뺀다")
    void selectsOnlyAbandonedOrdersByPaymentState() {
        long noPayment = insertOrder("ORD-NO-PAYMENT", "PENDING", OLD, false);
        long onlinePending = insertOrder("ORD-ONLINE-PENDING", "PENDING", OLD.plusMinutes(1), false);
        insertPayment(onlinePending, "CREDIT_CARD", "PENDING", null);
        long failed = insertOrder("ORD-FAILED", "PENDING", OLD.plusMinutes(2), false);
        insertPayment(failed, "KAKAO_PAY", "FAILED", "TOSS");
        long pgAttempted = insertOrder("ORD-PG-ATTEMPTED", "PENDING", OLD.plusMinutes(3), false);
        insertPayment(pgAttempted, "CREDIT_CARD", "PENDING", "TOSS");
        long onSite = insertOrder("ORD-ON-SITE", "PENDING", OLD.plusMinutes(4), false);
        insertPayment(onSite, "CASH_ON_SITE", "PENDING", null);
        long completed = insertOrder("ORD-COMPLETED", "PENDING", OLD.plusMinutes(5), false);
        insertPayment(completed, "CREDIT_CARD", "COMPLETED", "TOSS");
        long cancelled = insertOrder("ORD-CANCELLED", "PENDING", OLD.plusMinutes(6), false);
        insertPayment(cancelled, "CREDIT_CARD", "CANCELLED", "TOSS");

        List<OrderId> targets = orderLoadPort.findAllAbandonedPendingIds(CUTOFF, 100);

        assertThat(targets).extracting(OrderId::value).containsExactly(noPayment, onlinePending, failed);
    }

    @Test
    @DisplayName("기준 시각 이후 주문·PENDING이 아닌 주문은 빼고, 소프트 삭제된 주문은 포함한다")
    void excludesRecentAndNonPendingButIncludesDeleted() {
        insertOrder("ORD-RECENT", "PENDING", CUTOFF, false);
        insertOrder("ORD-CONFIRMED", "CONFIRMED", OLD, false);
        long deleted = insertOrder("ORD-DELETED", "PENDING", OLD.plusMinutes(1), true);

        List<OrderId> targets = orderLoadPort.findAllAbandonedPendingIds(CUTOFF, 100);

        assertThat(targets).extracting(OrderId::value).containsExactly(deleted);
    }

    @Test
    @DisplayName("대상이 limit을 넘으면 오래된 주문부터 limit건만 돌려준다")
    void limitsToOldestOrders() {
        insertOrder("ORD-THIRD", "PENDING", OLD.plusMinutes(3), false);
        long first = insertOrder("ORD-FIRST", "PENDING", OLD.plusMinutes(1), false);
        long second = insertOrder("ORD-SECOND", "PENDING", OLD.plusMinutes(2), false);

        List<OrderId> targets = orderLoadPort.findAllAbandonedPendingIds(CUTOFF, 2);

        assertThat(targets).extracting(OrderId::value).containsExactly(first, second);
    }

    private long insertOrder(String orderNumber, String orderStatus, LocalDateTime createdAt, boolean deleted) {
        jdbc.update("""
            INSERT INTO ORDERS (member_id, shop_id, order_number, order_method, order_status, orderer_name, orderer_phone,
                                final_amount, created_at, updated_at, is_deleted)
            VALUES (7, 1, ?, 'TAKEOUT', ?, '주문자', '01012345678', 21000, ?, ?, ?)
            """, orderNumber, orderStatus, createdAt, createdAt, deleted);
        return jdbc.queryForObject("SELECT id FROM ORDERS WHERE order_number = ?", Long.class, orderNumber);
    }

    private void insertPayment(long orderId, String paymentMethod, String paymentStatus, String pgProvider) {
        jdbc.update("""
            INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_provider, created_at, updated_at)
            VALUES (?, ?, ?, 21000, ?, ?, ?)
            """, orderId, paymentMethod, paymentStatus, pgProvider, OLD, OLD);
    }

    @SpringBootConfiguration
    @EntityScan(basePackages = {
        "com.tastyhouse.infrastructure.jpa.order.persistence",
        "com.tastyhouse.infrastructure.jpa.payment.persistence"
    })
    @EnableJpaRepositories(basePackageClasses = OrderJpaRepository.class)
    static class OrderPersistenceTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
