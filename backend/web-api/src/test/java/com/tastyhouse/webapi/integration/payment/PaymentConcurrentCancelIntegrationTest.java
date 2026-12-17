package com.tastyhouse.webapi.integration.payment;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.in.PaymentCancelCommand;
import com.tastyhouse.application.payment.port.in.PaymentCancelUseCase;
import com.tastyhouse.application.payment.port.in.PaymentRefundRequestCommand;
import com.tastyhouse.application.payment.port.in.PaymentRefundRequestUseCase;
import com.tastyhouse.application.payment.port.out.PgCancelResult;
import com.tastyhouse.application.shared.error.ErrorResponses;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentConcurrentCancelIntegrationTest extends IntegrationTestSupport {

    private static final Logger log = LoggerFactory.getLogger(PaymentConcurrentCancelIntegrationTest.class);

    private static final String CANCEL_PATH = "/api/payments/v1/{id}/cancel";
    private static final String CANCEL_REASON = "고객 단순 변심";
    private static final String REFUND_REASON = "상품 불량";
    private static final String POINT_REFUND_REASON = "결제 취소 환불";
    private static final String PG_TID = "integration-concurrent-cancel-payment-key";
    private static final String PG_ORDER_ID = "integration-concurrent-cancel-pg-order-1";
    private static final int PRODUCT_AMOUNT = 10_000;
    private static final int COUPON_DISCOUNT = 1_000;
    private static final int USED_POINT = 500;
    private static final int POINT_BALANCE_AFTER_USE = 500;
    private static final int POINT_BALANCE_AFTER_REFUND = 1_000;
    private static final int PAID_AMOUNT = 10_000;
    private static final int OVER_HALF_REFUND = 6_000;
    private static final int REMAINING_REFUND = 4_000;
    private static final long TIMEOUT_SECONDS = 20;

    @Autowired
    private PaymentCancelUseCase paymentCancelUseCase;

    @Autowired
    private PaymentRefundRequestUseCase paymentRefundRequestUseCase;

    private long ownerId;
    private long shopId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedOwnerAndShop() {
        ownerId = fixtures.insertMember("concurrent-cancel-owner");
        shopId = fixtures.insertShop("동시 취소 통합 테스트 가게");
    }

    @Test
    @DisplayName("D1 같은 결제를 동시에 2번 취소하면 SUCCESS 1건·ALREADY_CANCELLED 1건이고 쿠폰 복원·포인트 환급·정산 행이 한 번만 반영된다")
    void concurrentCancelRestoresBenefitsOnce() throws Exception {
        long memberCouponId = fixtures.insertUsedBenefits(
            ownerId, "동시 취소 복원 쿠폰", COUPON_DISCOUNT, USED_POINT, POINT_BALANCE_AFTER_USE
        );
        orderId = fixtures.insertDiscountedOrder(
            ownerId, shopId, "INTEGRATION-D1-1", "CONFIRMED",
            PRODUCT_AMOUNT, memberCouponId, COUPON_DISCOUNT, USED_POINT
        );
        paymentId = fixtures.insertCompletedTossPayment(
            orderId, PG_TID, PG_ORDER_ID, PRODUCT_AMOUNT - COUPON_DISCOUNT - USED_POINT
        );
        given(pgPaymentGatewayPort.cancelPayment(any(), any(), any()))
            .willReturn(new PgCancelResult(true, null, null, null));
        PaymentCancelCommand command = new PaymentCancelCommand(ownerId, paymentId, CANCEL_REASON);

        List<Outcome<String>> outcomes = runConcurrently(2,
            () -> paymentCancelUseCase.cancelPayment(command).cancelCode());

        log.info("D1 PG cancelPayment 호출 횟수 = {}", pgCancelInvocationCount());
        assertThat(outcomes)
            .allSatisfy(outcome -> assertThat(outcome.failure()).as("실패 예외: %s", describe(outcome.failure())).isNull());
        assertThat(outcomes).extracting(Outcome::value).containsExactlyInAnyOrder("SUCCESS", "ALREADY_CANCELLED");
        assertThat(paymentStatus()).isEqualTo("CANCELLED");
        assertThat(orderStatus()).isEqualTo("CANCELLED");
        assertThat(couponUsed(memberCouponId)).isFalse();
        assertThat(pointBalance()).isEqualTo(POINT_BALANCE_AFTER_REFUND);
        List<Map<String, Object>> refunds = pointRefundHistories();
        assertThat(refunds).hasSize(1);
        assertThat(refunds.get(0)).containsEntry("point_amount", USED_POINT).containsEntry("reason", POINT_REFUND_REASON);
        List<Map<String, Object>> settlements = settlementCountsByType();
        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0))
            .containsEntry("settlement_type", "CANCELLATION")
            .containsEntry("row_count", 1L);
    }

    @Test
    @DisplayName("D2 승인 결과를 기다리는 결제(PENDING·pg_provider 있음)를 취소하면 409 PAYMENT_CANCEL_UNCONFIRMED이고 PG 취소 0회·결제와 주문이 그대로다")
    void awaitingPgPaymentCancelIsRejected() throws Exception {
        orderId = fixtures.insertPendingOrder(ownerId, shopId, "INTEGRATION-D2-1", PAID_AMOUNT);
        paymentId = fixtures.insertAwaitingPgPayment(orderId, PG_ORDER_ID, PAID_AMOUNT);

        cancel()
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_CANCEL_UNCONFIRMED"));

        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any());
        assertThat(paymentStatus()).isEqualTo("PENDING");
        assertThat(orderStatus()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("D2 대조 pg_provider가 없는 대기 결제는 같은 요청으로 200 SUCCESS이고 PG 호출 없이 결제와 주문이 취소된다")
    void pendingPaymentWithoutPgIsCancelled() throws Exception {
        orderId = fixtures.insertPendingOrder(ownerId, shopId, "INTEGRATION-D2-2", PAID_AMOUNT);
        paymentId = fixtures.insertPendingCardPayment(orderId, PG_ORDER_ID, PAID_AMOUNT);

        cancel()
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.code").value("SUCCESS"));

        verify(pgPaymentGatewayPort, never()).cancelPayment(any(), any(), any());
        assertThat(paymentStatus()).isEqualTo("CANCELLED");
        assertThat(orderStatus()).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("D3 결제액의 60% 환불 요청 2건이 동시에 오면 1건만 접수되고 1건은 400 PAYMENT_REFUND_AMOUNT_EXCEEDED이며 요청 누적액이 결제액을 넘지 않는다")
    void concurrentRefundRequestsStayWithinPaidAmount() throws Exception {
        seedCompletedPaymentForRefund("INTEGRATION-D3-1");
        PaymentRefundRequestCommand command =
            new PaymentRefundRequestCommand(ownerId, paymentId, OVER_HALF_REFUND, REFUND_REASON);

        List<Outcome<Long>> outcomes = runConcurrently(2, () -> paymentRefundRequestUseCase.requestRefund(command));

        List<Outcome<Long>> successes = outcomes.stream().filter(outcome -> outcome.failure() == null).toList();
        List<RuntimeException> failures = outcomes.stream()
            .map(Outcome::failure)
            .filter(failure -> failure != null)
            .toList();
        assertThat(successes).hasSize(1);
        assertThat(failures).hasSize(1);
        assertErrorCode(failures.get(0), "PAYMENT_REFUND_AMOUNT_EXCEEDED", 400);
        assertThat(refundRowCount()).isEqualTo(1);
        assertThat(refundAmountSum()).isEqualTo(OVER_HALF_REFUND).isLessThanOrEqualTo(PAID_AMOUNT);
    }

    @Test
    @DisplayName("D3 대조 순차로 6,000원과 4,000원을 요청하면 둘 다 접수되고 누적액이 결제액과 같다")
    void sequentialRefundRequestsUpToPaidAmountAreAccepted() {
        seedCompletedPaymentForRefund("INTEGRATION-D3-2");

        Long first = paymentRefundRequestUseCase.requestRefund(
            new PaymentRefundRequestCommand(ownerId, paymentId, OVER_HALF_REFUND, REFUND_REASON));
        Long second = paymentRefundRequestUseCase.requestRefund(
            new PaymentRefundRequestCommand(ownerId, paymentId, REMAINING_REFUND, REFUND_REASON));

        assertThat(first).isNotNull();
        assertThat(second).isNotNull().isNotEqualTo(first);
        assertThat(refundRowCount()).isEqualTo(2);
        assertThat(refundAmountSum()).isEqualTo(PAID_AMOUNT);
    }

    private void seedCompletedPaymentForRefund(String orderNumber) {
        orderId = fixtures.insertOrder(ownerId, shopId, orderNumber, "COMPLETED", PAID_AMOUNT);
        paymentId = fixtures.insertCompletedTossPayment(orderId, PG_TID, PG_ORDER_ID, PAID_AMOUNT);
    }

    private ResultActions cancel() throws Exception {
        String body = """
            {"cancelReason":"%s"}
            """.formatted(CANCEL_REASON);
        return mockMvc.perform(post(CANCEL_PATH, paymentId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(ownerId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private <T> List<Outcome<T>> runConcurrently(int threads, Supplier<T> call) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Outcome<T>>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(captureOutcome(start, call)));
            }
            start.countDown();
            List<Outcome<T>> outcomes = new ArrayList<>();
            for (Future<Outcome<T>> future : futures) {
                outcomes.add(future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
            return outcomes;
        } finally {
            executor.shutdownNow();
        }
    }

    private <T> Callable<Outcome<T>> captureOutcome(CountDownLatch start, Supplier<T> call) {
        return () -> {
            start.await();
            try {
                return new Outcome<>(call.get(), null);
            } catch (RuntimeException e) {
                return new Outcome<>(null, e);
            }
        };
    }

    private String describe(Throwable failure) {
        if (failure == null) {
            return "없음";
        }
        return ErrorResponses.resolve(failure)
            .map(error -> error.code() + "(" + error.status() + ")")
            .orElse("코드 없음") + " " + failure;
    }

    private void assertErrorCode(Throwable failure, String expectedCode, int expectedStatus) {
        assertThat(ErrorResponses.resolve(failure))
            .as("실패 예외: %s", failure)
            .hasValueSatisfying(error -> {
                assertThat(error.code()).isEqualTo(expectedCode);
                assertThat(error.status()).isEqualTo(expectedStatus);
            });
    }

    private long pgCancelInvocationCount() {
        return mockingDetails(pgPaymentGatewayPort).getInvocations().stream()
            .filter(invocation -> invocation.getMethod().getName().equals("cancelPayment"))
            .count();
    }

    private String paymentStatus() {
        return jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, paymentId);
    }

    private String orderStatus() {
        return jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
    }

    private Boolean couponUsed(long memberCouponId) {
        return jdbc.queryForObject("SELECT is_used FROM MEMBER_COUPON WHERE id = ?", Boolean.class, memberCouponId);
    }

    private Integer pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, ownerId);
    }

    private List<Map<String, Object>> pointRefundHistories() {
        return jdbc.queryForList(
            "SELECT point_amount, reason FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'REFUND'", ownerId);
    }

    private List<Map<String, Object>> settlementCountsByType() {
        return jdbc.queryForList(
            "SELECT settlement_type, COUNT(*) AS row_count FROM PAYMENT_BENEFIT_SETTLEMENT WHERE payment_id = ? "
                + "GROUP BY settlement_type",
            paymentId);
    }

    private int refundRowCount() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM PAYMENT_REFUND WHERE payment_id = ?", Integer.class, paymentId);
        return count;
    }

    private int refundAmountSum() {
        Integer sum = jdbc.queryForObject(
            "SELECT COALESCE(SUM(refund_amount), 0) FROM PAYMENT_REFUND WHERE payment_id = ?", Integer.class, paymentId);
        return sum;
    }

    private record Outcome<T>(T value, RuntimeException failure) {
    }
}
