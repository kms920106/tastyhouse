package com.tastyhouse.webapi.integration.payment;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.application.payment.port.out.PgConfirmFailure;
import com.tastyhouse.application.payment.port.out.PgConfirmResult;
import com.tastyhouse.application.payment.port.out.TossPaymentDetail;
import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PaymentConfirmIntegrationTest extends IntegrationTestSupport {

    private static final Logger log = LoggerFactory.getLogger(PaymentConfirmIntegrationTest.class);

    private static final String CONFIRM_PATH = "/api/payments/v1/toss/confirm";
    private static final String PAYMENT_KEY = "integration-payment-key";
    private static final String PG_ORDER_ID = "integration-pg-order-1";
    private static final int AMOUNT = 10_000;
    private static final int CONCURRENT_REQUESTS = 2;
    private static final int IDEMPOTENCY_KEY_ARGUMENT = 5;
    private static final long CONCURRENCY_TIMEOUT_SECONDS = 10;

    private long ownerId;
    private long otherMemberId;
    private long orderId;
    private long paymentId;

    @BeforeEach
    void seedPendingPayment() {
        ownerId = fixtures.insertMember("payment-owner");
        otherMemberId = fixtures.insertMember("payment-other");
        long shopId = fixtures.insertShop("결제 승인 통합 테스트 가게");
        orderId = fixtures.insertPendingOrder(ownerId, shopId, "INTEGRATION-ORDER-1", AMOUNT);
        paymentId = fixtures.insertPendingCardPayment(orderId, PG_ORDER_ID, AMOUNT);
    }

    @Test
    @DisplayName("P1 본인 결제를 올바른 금액으로 승인하면 200이고 결제 COMPLETED·주문 CONFIRMED·토스 거래기록 1행이 남는다")
    void confirmSucceeds() throws Exception {
        stubPgApproved();

        confirm(ownerId, AMOUNT)
            .andExpect(status().isOk());

        assertPayment("COMPLETED");
        assertThat(paymentPgTid()).isEqualTo(PAYMENT_KEY);
        assertOrder("CONFIRMED");
        assertThat(tossRecordCount()).isEqualTo(1);
        verify(pgPaymentGatewayPort, times(1)).confirmPayment(any(), any(), any(), any(), anyInt(), any());
    }

    @Test
    @DisplayName("P2 요청 금액이 결제 금액과 다르면 400 PAYMENT_AMOUNT_MISMATCH이고 PG를 호출하지 않으며 DB는 그대로다")
    void amountMismatchIsRejectedBeforePg() throws Exception {
        stubPgApproved();

        confirm(ownerId, 9_000)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_AMOUNT_MISMATCH"));

        verify(pgPaymentGatewayPort, never()).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertPayment("PENDING");
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
    }

    @Test
    @DisplayName("P3 남의 결제를 승인하려 하면 403 PAYMENT_ACCESS_DENIED이고 PG를 호출하지 않으며 DB는 그대로다")
    void otherMemberIsDenied() throws Exception {
        stubPgApproved();

        confirm(otherMemberId, AMOUNT)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_ACCESS_DENIED"));

        verify(pgPaymentGatewayPort, never()).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertPayment("PENDING");
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
    }

    @Test
    @DisplayName("P4 승인 완료 후 같은 요청을 다시 보내면 400 PAYMENT_NOT_PENDING_APPROVAL이고 PG 추가 호출과 거래기록 추가가 없다")
    void sequentialReconfirmIsRejected() throws Exception {
        stubPgApproved();
        confirm(ownerId, AMOUNT)
            .andExpect(status().isOk());

        confirm(ownerId, AMOUNT)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_PENDING_APPROVAL"));

        verify(pgPaymentGatewayPort, times(1)).confirmPayment(any(), any(), any(), any(), anyInt(), any());
        assertPayment("COMPLETED");
        assertOrder("CONFIRMED");
        assertThat(tossRecordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("P5 같은 승인 요청 2건이 동시에 와도 하나는 200이고 결제·주문·토스 거래기록은 한 번만 반영되며, PG를 두 번 불러도 멱등키는 같다")
    void concurrentConfirmAppliesOnce() throws Exception {
        stubPgApproved();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> futures = new ArrayList<>();
            for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                Callable<Integer> request = () -> {
                    start.await();
                    return confirm(ownerId, AMOUNT).andReturn().getResponse().getStatus();
                };
                futures.add(executor.submit(request));
            }
            start.countDown();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(CONCURRENCY_TIMEOUT_SECONDS, TimeUnit.SECONDS));
            }
        } finally {
            executor.shutdownNow();
        }

        List<String> idempotencyKeys = mockingDetails(pgPaymentGatewayPort).getInvocations().stream()
            .filter(invocation -> invocation.getMethod().getName().equals("confirmPayment"))
            .map(invocation -> invocation.<String>getArgument(IDEMPOTENCY_KEY_ARGUMENT))
            .toList();
        log.info("P5 동시 중복 승인 — 응답 상태={}, PG confirmPayment 호출 횟수={}", statuses, idempotencyKeys.size());

        assertThat(statuses).contains(200);
        assertThat(statuses).allMatch(status -> status == 200 || status == 400);
        assertThat(idempotencyKeys).isNotEmpty().doesNotContainNull();
        assertThat(Set.copyOf(idempotencyKeys)).hasSize(1);
        assertPayment("COMPLETED");
        assertOrder("CONFIRMED");
        assertThat(tossRecordCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("P6 PG가 승인을 거절하면 400 PAYMENT_APPROVAL_FAILED이고 결제 FAILED·주문 PENDING·거래기록 0행이다")
    void pgRejectionFailsPayment() throws Exception {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(rejectedResult());

        confirm(ownerId, AMOUNT)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_FAILED"));

        assertPayment("FAILED");
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
    }

    @Test
    @DisplayName("P7 PG가 승인했지만 응답 금액이 결제 금액과 다르면 503 PAYMENT_APPROVAL_UNCONFIRMED이고 결제·주문은 PENDING·거래기록 0행이다")
    void differentApprovedAmountIsNotApplied() throws Exception {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(approvedResult(9_000));

        confirm(ownerId, AMOUNT)
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.errorCode").value("PAYMENT_APPROVAL_UNCONFIRMED"));

        assertPayment("PENDING");
        assertOrder("PENDING");
        assertThat(tossRecordCount()).isZero();
    }

    private ResultActions confirm(long memberId, int amount) throws Exception {
        String body = """
            {"paymentKey":"%s","pgOrderId":"%s","amount":%d}
            """.formatted(PAYMENT_KEY, PG_ORDER_ID, amount);
        return mockMvc.perform(post(CONFIRM_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private void stubPgApproved() {
        given(pgPaymentGatewayPort.confirmPayment(any(), any(), any(), any(), anyInt(), any()))
            .willReturn(approvedResult(AMOUNT));
    }

    private PgConfirmResult approvedResult(int approvedAmount) {
        LocalDateTime approvedAt = LocalDateTime.now();
        return new PgConfirmResult(
            true,
            PAYMENT_KEY,
            "DONE",
            approvedAmount,
            approvedAt,
            "https://receipt.example.com/integration",
            "신한",
            "1234-****-****-5678",
            0,
            null,
            null,
            null,
            approvedDetail(approvedAt)
        );
    }

    private PgConfirmResult rejectedResult() {
        return new PgConfirmResult(
            false,
            PAYMENT_KEY,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "REJECT_CARD_PAYMENT",
            "카드 승인이 거절되었습니다.",
            PgConfirmFailure.REJECTED,
            null
        );
    }

    private TossPaymentDetail approvedDetail(LocalDateTime approvedAt) {
        return new TossPaymentDetail(
            "2022-11-16",
            PAYMENT_KEY,
            "NORMAL",
            PG_ORDER_ID,
            "통합 테스트 주문",
            "tvivarepublica",
            "KRW",
            "카드",
            AMOUNT,
            AMOUNT,
            "DONE",
            approvedAt,
            approvedAt,
            false,
            "integration-transaction-key",
            9_091,
            909,
            false,
            0,
            0,
            true,
            AMOUNT,
            "4V",
            "41",
            "12345678****567*",
            0,
            "00000000",
            false,
            "신용",
            "개인",
            "READY",
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            "https://receipt.example.com/integration",
            "https://checkout.example.com/integration",
            null,
            null,
            "KR"
        );
    }

    private void assertPayment(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT payment_status FROM PAYMENT WHERE id = ?", String.class, paymentId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private String paymentPgTid() {
        Map<String, Object> row = jdbc.queryForMap("SELECT pg_tid FROM PAYMENT WHERE id = ?", paymentId);
        return (String) row.get("pg_tid");
    }

    private void assertOrder(String expectedStatus) {
        String actual = jdbc.queryForObject("SELECT order_status FROM ORDERS WHERE id = ?", String.class, orderId);
        assertThat(actual).isEqualTo(expectedStatus);
    }

    private int tossRecordCount() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM TOSS_PAYMENT_RECORD WHERE payment_id = ?", Integer.class, paymentId);
        return count == null ? 0 : count;
    }
}
