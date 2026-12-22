package com.tastyhouse.ceoapi.integration.payment;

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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.in.PaymentOnSiteCompleteCommand;
import com.tastyhouse.application.payment.port.in.PaymentOnSiteCompleteUseCase;
import com.tastyhouse.application.shared.error.ErrorResponses;
import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentOnSiteCompleteIntegrationTest extends IntegrationTestSupport {

    private static final String COMPLETE_PATH = "/api/shops/v1/{id}/payments/{paymentId}/complete";
    private static final String CASH_ON_SITE = "CASH_ON_SITE";
    private static final String ONLINE_METHOD = "CREDIT_CARD";
    private static final String ONLINE_PG_PROVIDER = "TOSS";
    private static final String EARN_REASON = "현장 현금 결제 적립 (10%)";
    private static final int ORDER_AMOUNT = 10_000;
    private static final int INITIAL_POINT = 500;
    private static final int EARNED_POINT = 1_000;
    private static final int POINT_AFTER_EARN = 1_500;
    private static final long TIMEOUT_SECONDS = 20;

    @Autowired
    private PaymentOnSiteCompleteUseCase paymentOnSiteCompleteUseCase;

    private long ownerCeoId;
    private long otherCeoId;
    private long memberId;
    private long shopId;
    private long otherShopId;
    private long orderId;
    private long paymentId;
    private int orderSequence;

    @BeforeEach
    void seedShopsAndMember() {
        ownerCeoId = fixtures.insertCeo("onsite-ceo-s");
        otherCeoId = fixtures.insertCeo("onsite-ceo-t");
        memberId = fixtures.insertMember("onsite-member-a");
        shopId = fixtures.insertShop(ownerCeoId, "현장결제 통합 테스트 가게 S");
        otherShopId = fixtures.insertShop(otherCeoId, "현장결제 통합 테스트 가게 T");
        fixtures.insertPoint(memberId, INITIAL_POINT);
        orderSequence = 0;
    }

    @Test
    @DisplayName("O1 다른 가게 점주가 남의 가게 현장결제를 완료하면 403 SHOP_ACCESS_DENIED이고 결제·주문·포인트가 그대로다")
    void otherShopOwnerIsDenied() throws Exception {
        seedOnSitePayment(CASH_ON_SITE);

        complete(tokens.ceo(otherCeoId), shopId, paymentId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertNotCompleted(paymentId, orderId);
    }

    @Test
    @DisplayName("O2 자기 가게 경로로 다른 가게 결제를 완료하면 존재를 숨기는 404 PAYMENT_NOT_FOUND이고 그 결제는 그대로다")
    void paymentOfOtherShopIsHiddenAsNotFound() throws Exception {
        seedOtherShopPayment();

        complete(tokens.ceo(ownerCeoId), shopId, paymentId)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_FOUND"));

        assertNotCompleted(paymentId, orderId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CASH_ON_SITE", "CARD_ON_SITE"})
    @DisplayName("O3 가게 점주가 자기 가게 현장결제를 완료하면 200이고 결제 COMPLETED·주문 CONFIRMED·포인트 10%가 한 번 적립된다")
    void ownerCompletesOnSitePayment(String paymentMethod) throws Exception {
        seedOnSitePayment(paymentMethod);

        complete(tokens.ceo(ownerCeoId), shopId, paymentId)
            .andExpect(status().isOk());

        assertCompletedOnce(paymentId, orderId);
    }

    @Test
    @DisplayName("O4 이미 완료한 현장결제를 다시 완료하면 400 PAYMENT_NOT_PENDING이고 포인트가 이중 적립되지 않는다")
    void repeatedCompleteDoesNotEarnTwice() throws Exception {
        seedOnSitePayment(CASH_ON_SITE);
        String ownerToken = tokens.ceo(ownerCeoId);
        complete(ownerToken, shopId, paymentId)
            .andExpect(status().isOk());
        assertCompletedOnce(paymentId, orderId);

        complete(ownerToken, shopId, paymentId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_PENDING"));

        assertCompletedOnce(paymentId, orderId);
    }

    @Test
    @DisplayName("O5 온라인 카드 대기 결제를 현장결제로 완료하면 400 PAYMENT_NOT_ON_SITE이고 결제·주문·포인트가 그대로다")
    void onlinePaymentCannotBeCompletedOnSite() throws Exception {
        seedOnlinePayment();

        complete(tokens.ceo(ownerCeoId), shopId, paymentId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_ON_SITE"));

        assertNotCompleted(paymentId, orderId);
    }

    @Test
    @DisplayName("O6 같은 현장결제를 동시에 2번 완료하면 성공 1건·PAYMENT_NOT_PENDING 1건이고 포인트가 한 번만 적립된다")
    void concurrentCompleteEarnsOnce() throws Exception {
        seedOnSitePayment(CASH_ON_SITE);
        PaymentOnSiteCompleteCommand command = PaymentOnSiteCompleteCommand.of(ownerCeoId, shopId, paymentId);

        List<Outcome<Long>> outcomes = runConcurrently(2,
            () -> paymentOnSiteCompleteUseCase.completeOnSitePayment(command));

        List<Outcome<Long>> successes = outcomes.stream().filter(outcome -> outcome.failure() == null).toList();
        List<Outcome<Long>> failures = outcomes.stream().filter(outcome -> outcome.failure() != null).toList();
        assertThat(successes).hasSize(1);
        assertThat(successes.get(0).value()).isEqualTo(paymentId);
        assertThat(failures).hasSize(1);
        assertErrorCode(failures.get(0).failure(), "PAYMENT_NOT_PENDING", 400);
        assertCompletedOnce(paymentId, orderId);
    }

    @Test
    @DisplayName("O7 회원 취소가 커밋된 현장결제(결제·주문 CANCELLED)를 점주가 완료하면 400 PAYMENT_NOT_PENDING이고 적립 이력 0행·ON_SITE_EARN 정산 0행, 결제·주문은 CANCELLED 그대로다(허용 대조 O3)")
    void completeAfterCommittedCancelIsRejected() throws Exception {
        seedOnSitePayment(CASH_ON_SITE);
        fixtures.setPaymentStatus(paymentId, "CANCELLED");
        fixtures.setOrderStatus(orderId, "CANCELLED");

        complete(tokens.ceo(ownerCeoId), shopId, paymentId)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_PENDING"));

        assertThat(paymentStatus(paymentId)).isEqualTo("CANCELLED");
        assertThat(orderStatus(orderId)).isEqualTo("CANCELLED");
        assertThat(orderEarnedPoint(orderId)).isZero();
        assertThat(settlements(paymentId)).isEmpty();
        assertThat(pointBalance()).isEqualTo(INITIAL_POINT);
        assertThat(earnedHistories()).isEmpty();
    }

    private void seedOnSitePayment(String paymentMethod) {
        seedPayment(shopId, paymentMethod, null);
    }

    private void seedOtherShopPayment() {
        seedPayment(otherShopId, CASH_ON_SITE, null);
    }

    private void seedOnlinePayment() {
        seedPayment(shopId, ONLINE_METHOD, ONLINE_PG_PROVIDER);
    }

    private void seedPayment(long targetShopId, String paymentMethod, String pgProvider) {
        orderSequence++;
        String orderNumber = "INTEGRATION-ONSITE-" + orderSequence;
        orderId = fixtures.insertPendingOrder(memberId, targetShopId, orderNumber, ORDER_AMOUNT);
        paymentId = fixtures.insertPendingPayment(orderId, paymentMethod, pgProvider, orderNumber + "-PG", ORDER_AMOUNT);
    }

    private ResultActions complete(String token, long targetShopId, long targetPaymentId) throws Exception {
        return mockMvc.perform(post(COMPLETE_PATH, targetShopId, targetPaymentId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private void assertNotCompleted(long targetPaymentId, long targetOrderId) {
        assertThat(paymentStatus(targetPaymentId)).isEqualTo("PENDING");
        assertThat(orderStatus(targetOrderId)).isEqualTo("PENDING");
        assertThat(orderEarnedPoint(targetOrderId)).isZero();
        assertThat(settlements(targetPaymentId)).isEmpty();
        assertThat(pointBalance()).isEqualTo(INITIAL_POINT);
        assertThat(earnedHistories()).isEmpty();
    }

    private void assertCompletedOnce(long targetPaymentId, long targetOrderId) {
        assertThat(paymentStatus(targetPaymentId)).isEqualTo("COMPLETED");
        assertThat(paymentApprovedAt(targetPaymentId)).isNotNull();
        assertThat(orderStatus(targetOrderId)).isEqualTo("CONFIRMED");
        assertThat(orderEarnedPoint(targetOrderId)).isEqualTo(EARNED_POINT);
        List<Map<String, Object>> settlements = settlements(targetPaymentId);
        assertThat(settlements).hasSize(1);
        assertThat(settlements.get(0))
            .containsEntry("settlement_type", "ON_SITE_EARN")
            .containsEntry("status", "COMPLETED");
        assertThat(settlements.get(0).get("settled_at")).isNotNull();
        assertThat(pointBalance()).isEqualTo(POINT_AFTER_EARN);
        List<Map<String, Object>> earned = earnedHistories();
        assertThat(earned).hasSize(1);
        assertThat(earned.get(0))
            .containsEntry("point_amount", EARNED_POINT)
            .containsEntry("reason", EARN_REASON);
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

    private void assertErrorCode(Throwable failure, String expectedCode, int expectedStatus) {
        assertThat(ErrorResponses.resolve(failure))
            .as("실패 예외: %s", failure)
            .hasValueSatisfying(error -> {
                assertThat(error.code()).isEqualTo(expectedCode);
                assertThat(error.status()).isEqualTo(expectedStatus);
            });
    }

    private String paymentStatus(long targetPaymentId) {
        return jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, targetPaymentId);
    }

    private Object paymentApprovedAt(long targetPaymentId) {
        return jdbc.queryForObject("SELECT approved_at FROM PAYMENT WHERE id = ?", Object.class, targetPaymentId);
    }

    private String orderStatus(long targetOrderId) {
        return jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, targetOrderId);
    }

    private Integer orderEarnedPoint(long targetOrderId) {
        return jdbc.queryForObject("SELECT earned_point FROM ORDERS WHERE id = ?", Integer.class, targetOrderId);
    }

    private List<Map<String, Object>> settlements(long targetPaymentId) {
        return jdbc.queryForList(
            "SELECT settlement_type, status, settled_at FROM PAYMENT_BENEFIT_SETTLEMENT WHERE payment_id = ?",
            targetPaymentId);
    }

    private Integer pointBalance() {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private List<Map<String, Object>> earnedHistories() {
        return jdbc.queryForList(
            "SELECT point_amount, reason FROM POINT_HISTORY WHERE member_id = ? AND point_type = 'EARNED'",
            memberId);
    }

    private record Outcome<T>(T value, RuntimeException failure) {
    }
}
