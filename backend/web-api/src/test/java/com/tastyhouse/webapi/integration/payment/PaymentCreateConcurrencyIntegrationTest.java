package com.tastyhouse.webapi.integration.payment;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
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
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(OutputCaptureExtension.class)
class PaymentCreateConcurrencyIntegrationTest extends IntegrationTestSupport {

    private static final String PAYMENT_PATH = "/api/payments/v1";
    private static final int FINAL_AMOUNT = 10_000;
    private static final long RESPONSE_TIMEOUT_SECONDS = 20;
    private static final long LOCK_WAIT_TIMEOUT_MILLIS = 10_000;
    private static final long LOCK_WAIT_POLL_MILLIS = 100;
    private static final String CONFLICT_WARN_LOG = "BusinessException [PAYMENT_ALREADY_IN_PROGRESS]";

    private long memberId;
    private long orderId;

    @BeforeEach
    void seedPendingOrder() {
        memberId = fixtures.insertMember("payment-create-member");
        long shopId = fixtures.insertShop("결제 생성 동시성 통합 테스트 가게");
        orderId = fixtures.insertPendingOrder(memberId, shopId, "ORD-PAY-CREATE-1", FINAL_AMOUNT);
    }

    @Test
    @DisplayName("N0 같은 주문에 결제 생성을 순차로 2번 요청하면 첫 요청은 200과 결제 id, 두 번째는 409 PAYMENT_ALREADY_IN_PROGRESS이고 결제 행은 1개다")
    void sequentialDuplicateIsConflict() throws Exception {
        ResultActions first = createPayment().andExpect(status().isOk());
        first.andExpect(jsonPath("$.data").value(onlyPaymentId()));

        createPayment()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_ALREADY_IN_PROGRESS"));

        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("N1 다른 트랜잭션의 미커밋 결제 INSERT를 기다리던 요청은 그 트랜잭션이 커밋되면 500이 아니라 409 PAYMENT_ALREADY_IN_PROGRESS를 받고, 로그에는 WARN BusinessException이 남고 Hibernate의 Duplicate entry ERROR는 남지 않는다")
    void uniqueConflictAfterPassingExistenceCheckIsConflict(CapturedOutput output) throws Exception {
        int outputBefore = output.getAll().length();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection uncommitted = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean committed = false;
        try {
            uncommitted.setAutoCommit(false);
            insertUncommittedPayment(uncommitted);

            pending = executor.submit(() -> createPayment().andReturn().getResponse());
            awaitLockWait();
            uncommitted.commit();
            committed = true;

            MockHttpServletResponse response = pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(response.getStatus()).isEqualTo(409);
            assertThat(response.getContentAsString()).contains("\"errorCode\":\"PAYMENT_ALREADY_IN_PROGRESS\"");
        } finally {
            if (!committed) {
                rollbackQuietly(uncommitted);
            }
            uncommitted.close();
            awaitRequestQuietly(pending);
            executor.shutdownNow();
        }
        assertThat(paymentCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT pg_order_id FROM PAYMENT WHERE order_id = ?", String.class, orderId))
            .isEqualTo("pg-order-uncommitted");
        assertConflictLoggedOnlyAsWarn(output.getAll().substring(outputBefore));
    }

    @Test
    @DisplayName("N2 같은 주문에 결제 생성 2건을 동시에 보내면 상태는 정확히 200 하나와 409 하나이고 500은 없으며 결제 행은 1개이고, 로그에는 Hibernate의 Duplicate entry ERROR가 남지 않는다")
    void concurrentDuplicateYieldsOkAndConflict(CapturedOutput output) throws Exception {
        int outputBefore = output.getAll().length();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<MockHttpServletResponse>> futures = List.of(
                executor.submit(createAfter(start)),
                executor.submit(createAfter(start))
            );
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<MockHttpServletResponse> future : futures) {
                statuses.add(future.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS).getStatus());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            executor.shutdownNow();
        }
        assertThat(paymentCount()).isEqualTo(1);
        assertConflictLoggedOnlyAsWarn(output.getAll().substring(outputBefore));
    }

    private static void assertConflictLoggedOnlyAsWarn(String log) {
        assertThat(log)
            .contains(CONFLICT_WARN_LOG)
            .doesNotContain("Duplicate entry")
            .doesNotContain("SqlExceptionHelper")
            .doesNotContain("Unexpected error occurred");
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitRequestQuietly(Future<MockHttpServletResponse> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(RESPONSE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private Callable<MockHttpServletResponse> createAfter(CountDownLatch start) {
        return () -> {
            start.await();
            return createPayment().andReturn().getResponse();
        };
    }

    private ResultActions createPayment() throws Exception {
        String body = "{\"orderId\":" + orderId + ",\"paymentMethod\":\"CREDIT_CARD\"}";
        return mockMvc.perform(post(PAYMENT_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void insertUncommittedPayment(Connection connection) throws Exception {
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO PAYMENT (order_id, payment_method, payment_status, amount, pg_order_id, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)"
        )) {
            statement.setLong(1, orderId);
            statement.setString(2, "CREDIT_CARD");
            statement.setString(3, "PENDING");
            statement.setInt(4, FINAL_AMOUNT);
            statement.setString(5, "pg-order-uncommitted");
            statement.setTimestamp(6, now);
            statement.setTimestamp(7, now);
            statement.executeUpdate();
        }
    }

    private void awaitLockWait() throws Exception {
        long deadline = System.currentTimeMillis() + LOCK_WAIT_TIMEOUT_MILLIS;
        try (Connection root = openRootConnection();
             PreparedStatement statement = root.prepareStatement(
                 "SELECT COUNT(*) FROM information_schema.INNODB_TRX WHERE trx_state = 'LOCK WAIT'"
             )) {
            while (System.currentTimeMillis() < deadline) {
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    if (resultSet.getInt(1) > 0) {
                        return;
                    }
                }
                Thread.sleep(LOCK_WAIT_POLL_MILLIS);
            }
        }
        throw new AssertionError("결제 생성 요청이 " + LOCK_WAIT_TIMEOUT_MILLIS + "ms 안에 INSERT 잠금 대기에 들어가지 않았다");
    }

    private long onlyPaymentId() {
        return jdbc.queryForObject("SELECT id FROM PAYMENT WHERE order_id = ?", Long.class, orderId);
    }

    private int paymentCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM PAYMENT WHERE order_id = ?", Integer.class, orderId);
    }
}
