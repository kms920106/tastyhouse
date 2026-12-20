package com.tastyhouse.application.payment.service;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.application.payment.port.out.PgCancelLookupResult;
import com.tastyhouse.application.payment.port.out.PgCancelLookupStatus;
import com.tastyhouse.application.payment.port.out.PgCancelResult;
import com.tastyhouse.application.payment.port.out.PgConfirmResult;
import com.tastyhouse.application.payment.port.out.PgPaymentLookupResult;
import com.tastyhouse.application.payment.port.out.PgPaymentLookupStatus;
import com.tastyhouse.application.payment.port.out.PgProviderCode;
import com.tastyhouse.application.payment.port.out.PgProviderGatewayPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PgPaymentGatewayRouterTest {

    @Test
    @DisplayName("승인: 요청한 PG의 게이트웨이로 그대로 위임한다")
    void confirmPayment_routesToMatchingGateway() {
        GatewayStub toss = new GatewayStub(PgProviderCode.TOSS);
        GatewayStub kakao = new GatewayStub(PgProviderCode.KAKAO);
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of(toss, kakao));

        router.confirmPayment("KAKAO", 1L, "payment-key", "pg-order-1", 21000, "idempotency-key");

        assertThat(kakao.confirmCalls).containsExactly("pg-order-1:idempotency-key");
        assertThat(toss.confirmCalls).isEmpty();
    }

    @Test
    @DisplayName("취소: 요청한 PG의 게이트웨이로 그대로 위임한다")
    void cancelPayment_routesToMatchingGateway() {
        GatewayStub toss = new GatewayStub(PgProviderCode.TOSS);
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of(toss));

        router.cancelPayment("TOSS", "tid-1", "고객 변심", 10000);

        assertThat(toss.cancelCalls).containsExactly("tid-1");
    }

    @Test
    @DisplayName("결제 조회: 요청한 PG의 게이트웨이로 그대로 위임하고 결과를 돌려준다")
    void lookupPayment_routesToMatchingGateway() {
        GatewayStub toss = new GatewayStub(PgProviderCode.TOSS);
        GatewayStub kakao = new GatewayStub(PgProviderCode.KAKAO);
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of(toss, kakao));

        PgPaymentLookupResult lookup = router.lookupPayment("TOSS", "pg-order-1");

        assertThat(lookup.status()).isEqualTo(PgPaymentLookupStatus.APPROVED);
        assertThat(toss.lookupCalls).containsExactly("pg-order-1");
        assertThat(kakao.lookupCalls).isEmpty();
    }

    @Test
    @DisplayName("취소 확인 조회: 요청한 PG의 게이트웨이로 주문번호·paymentKey를 그대로 위임하고 결과를 돌려준다")
    void lookupCancellation_routesToMatchingGateway() {
        GatewayStub toss = new GatewayStub(PgProviderCode.TOSS);
        GatewayStub kakao = new GatewayStub(PgProviderCode.KAKAO);
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of(toss, kakao));

        PgCancelLookupResult lookup = router.lookupCancellation("TOSS", "pg-order-1", "tid-1");

        assertThat(lookup.status()).isEqualTo(PgCancelLookupStatus.CANCELED);
        assertThat(toss.cancelLookupCalls).containsExactly("pg-order-1:tid-1");
        assertThat(kakao.cancelLookupCalls).isEmpty();
    }

    @Test
    @DisplayName("미등록 PG로 결제 조회를 요청하면 PG_PROVIDER_UNSUPPORTED로 거절한다")
    void lookupPayment_rejectsUnregisteredProvider() {
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of(new GatewayStub(PgProviderCode.TOSS)));

        assertThatThrownBy(() -> router.lookupPayment("KAKAO", "pg-order-1"))
            .isInstanceOf(BusinessException.class)
            .satisfies(e -> assertThat(((BusinessException) e).getErrorCode()).isEqualTo(ApplicationErrorCode.PG_PROVIDER_UNSUPPORTED));
    }

    @Test
    @DisplayName("미등록 PG로 승인·취소를 요청하면 PG_PROVIDER_UNSUPPORTED로 거절한다")
    void unregisteredProvider_isRejected() {
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of(new GatewayStub(PgProviderCode.TOSS)));

        assertThatThrownBy(() -> router.confirmPayment("KAKAO", 1L, "payment-key", "pg-order-1", 21000, "idempotency-key"))
            .isInstanceOf(BusinessException.class)
            .satisfies(e -> assertThat(((BusinessException) e).getErrorCode()).isEqualTo(ApplicationErrorCode.PG_PROVIDER_UNSUPPORTED));
        assertThatThrownBy(() -> router.cancelPayment(null, "tid-1", "고객 변심", 10000))
            .isInstanceOf(BusinessException.class)
            .satisfies(e -> assertThat(((BusinessException) e).getErrorCode()).isEqualTo(ApplicationErrorCode.PG_PROVIDER_UNSUPPORTED));
    }

    @Test
    @DisplayName("supports: 등록된 PG만 true이고 미등록·null은 false다")
    void supports_reflectsRegisteredProviders() {
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of(new GatewayStub(PgProviderCode.TOSS)));

        assertThat(router.supports("TOSS")).isTrue();
        assertThat(router.supports("KAKAO")).isFalse();
        assertThat(router.supports(null)).isFalse();
    }

    @Test
    @DisplayName("게이트웨이가 하나도 없어도 생성되며 모든 PG를 지원하지 않는다")
    void emptyGateways_supportNothing() {
        PgPaymentGatewayRouter router = new PgPaymentGatewayRouter(List.of());

        assertThat(router.supports("TOSS")).isFalse();
    }

    @Test
    @DisplayName("같은 PG의 게이트웨이가 둘이면 생성 시점에 실패한다")
    void duplicateProvider_failsFast() {
        List<PgProviderGatewayPort> gateways = List.of(new GatewayStub(PgProviderCode.TOSS), new GatewayStub(PgProviderCode.TOSS));

        assertThatThrownBy(() -> new PgPaymentGatewayRouter(gateways))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("TOSS");
    }

    private static final class GatewayStub implements PgProviderGatewayPort {

        private final PgProviderCode provider;
        private final List<String> confirmCalls = new ArrayList<>();
        private final List<String> cancelCalls = new ArrayList<>();
        private final List<String> lookupCalls = new ArrayList<>();
        private final List<String> cancelLookupCalls = new ArrayList<>();

        private GatewayStub(PgProviderCode provider) {
            this.provider = provider;
        }

        @Override
        public PgProviderCode provider() {
            return provider;
        }

        @Override
        public PgConfirmResult confirmPayment(
            Long paymentId, String paymentKey, String pgOrderId, int amount, String idempotencyKey
        ) {
            confirmCalls.add(pgOrderId + ":" + idempotencyKey);
            return new PgConfirmResult(true, paymentKey, "DONE", amount, null, null, null, null, null, null, null, null, null);
        }

        @Override
        public PgCancelResult cancelPayment(String pgTid, String cancelReason, int refundableAmount) {
            cancelCalls.add(pgTid);
            return new PgCancelResult(true, null, null, null);
        }

        @Override
        public PgPaymentLookupResult lookupPayment(String pgOrderId) {
            lookupCalls.add(pgOrderId);
            return new PgPaymentLookupResult(
                PgPaymentLookupStatus.APPROVED,
                new PgConfirmResult(true, "payment-key", "DONE", 21000, null, null, null, null, null, null, null, null, null)
            );
        }

        @Override
        public PgCancelLookupResult lookupCancellation(String pgOrderId, String paymentKey) {
            cancelLookupCalls.add(pgOrderId + ":" + paymentKey);
            return new PgCancelLookupResult(PgCancelLookupStatus.CANCELED, "CANCELED");
        }
    }
}
