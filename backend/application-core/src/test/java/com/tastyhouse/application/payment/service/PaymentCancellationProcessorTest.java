package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.Optional;

import ch.qos.logback.classic.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.domain.payment.model.PaymentCancellationTarget;
import com.tastyhouse.domain.payment.model.PgProvider;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.PgCancelFailure;
import com.tastyhouse.application.payment.port.out.PgCancelLookupResult;
import com.tastyhouse.application.payment.port.out.PgCancelLookupStatus;
import com.tastyhouse.application.payment.port.out.PgCancelResult;
import com.tastyhouse.application.payment.port.out.PgPaymentGatewayPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.testsupport.shared.logging.LogCapture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentCancellationProcessorTest {

    private static final PaymentCancellationActor MEMBER = PaymentCancellationActor.member(MemberId.of(7L));
    private static final PaymentId PAYMENT_ID = PaymentId.of(200L);
    private static final OrderId ORDER_ID = OrderId.of(100L);
    private static final String PG_TID = "tid-1";
    private static final String PG_ORDER_ID = "pg-order-1";
    private static final int AMOUNT = 15000;
    private static final LocalDateTime CLAIMED_UNTIL = LocalDateTime.of(2026, 12, 20, 12, 2, 0);

    private PaymentCancellationExecutor cancellationExecutor;
    private PgPaymentGatewayPort pgPaymentGateway;
    private PaymentCancellationProcessor processor;
    private LogCapture logCapture;

    @BeforeEach
    void setUp() {
        cancellationExecutor = mock(PaymentCancellationExecutor.class);
        pgPaymentGateway = mock(PgPaymentGatewayPort.class);
        processor = new PaymentCancellationProcessor(cancellationExecutor, pgPaymentGateway);
        when(cancellationExecutor.applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), anyBoolean()))
            .thenReturn(PaymentCancelCode.SUCCESS);
        when(cancellationExecutor.claimInNewTx(any(PaymentId.class), any(LocalDateTime.class)))
            .thenReturn(Optional.of(CLAIMED_UNTIL));
        logCapture = LogCapture.attachTo(PaymentCancellationProcessor.class);
    }

    @AfterEach
    void detachLogCapture() {
        logCapture.detach();
    }

    @Test
    @DisplayName("취소: 담당 게이트웨이가 있는 PG의 완료 결제는 그 PG로 취소를 요청한 뒤 DB를 취소한다")
    void cancelPayment_callsPgWhenProviderSupported() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(true, null, null, null));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(pgPaymentGateway).cancelPayment("TOSS", PG_TID, "고객 변심", AMOUNT);
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(true));
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
    }

    @Test
    @DisplayName("취소: 담당 게이트웨이가 없는 PG의 완료 결제는 PG를 부르지 않고 DB만 취소해 SUCCESS를 돌려준다")
    void cancelPayment_skipsPgWhenProviderUnsupported() {
        givenTarget(PaymentCancellationTarget.cancellable(true, PgProvider.KAKAO, "tid-9", PG_ORDER_ID, AMOUNT));
        when(pgPaymentGateway.supports("KAKAO")).thenReturn(false);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(pgPaymentGateway, never()).cancelPayment(any(), any(), any(), anyInt());
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(true));
    }

    @Test
    @DisplayName("취소: PG가 확정 거절(REJECTED)하면 조회하지 않고 DB를 바꾸지 않은 채 CANCEL_FAILED를 돌려준다")
    void cancelPayment_returnsCancelFailedWhenPgRejects() {
        givenTossTarget();
        givenPgCancel(failure("NOT_CANCELABLE_PAYMENT", PgCancelFailure.REJECTED));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
        verifyNotApplied();
    }

    @Test
    @DisplayName("취소: PG 취소 요청이 예외로 끝나면 결과 불명으로 보고 조회해, 취소가 확인되면 반영하고 SUCCESS를 돌려준다")
    void cancelPayment_appliesWhenPgCallThrowsAndLookupConfirms() {
        givenTossTarget();
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(pgPaymentGateway.cancelPayment("TOSS", PG_TID, "고객 변심", AMOUNT)).thenThrow(new IllegalStateException("boom"));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(pgPaymentGateway).lookupCancellation("TOSS", PG_ORDER_ID, PG_TID);
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(true));
    }

    @Test
    @DisplayName("취소: PG 취소 요청이 예외로 끝나고 조회가 NOT_CANCELED면 DB를 바꾸지 않고 PG_CANCEL_UNKNOWN 에러 로그를 남긴 뒤 CANCEL_FAILED를 돌려준다")
    void cancelPayment_failsWhenPgCallThrowsAndLookupNotCanceled() {
        givenTossTarget();
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(pgPaymentGateway.cancelPayment("TOSS", PG_TID, "고객 변심", AMOUNT)).thenThrow(new IllegalStateException("boom"));
        givenLookup(PgCancelLookupStatus.NOT_CANCELED, "DONE");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verify(pgPaymentGateway).lookupCancellation("TOSS", PG_ORDER_ID, PG_TID);
        verifyNotApplied();
        assertUnknownMarkerLogged();
    }

    @Test
    @DisplayName("취소: PG 취소 요청이 예외로 끝나도 주문번호가 없으면 조회하지 않고 PG_CANCEL_UNKNOWN 에러 로그를 남긴 뒤 CANCEL_FAILED를 돌려준다")
    void cancelPayment_failsWhenPgCallThrowsWithoutPgOrderId() {
        givenTarget(PaymentCancellationTarget.cancellable(true, PgProvider.TOSS, PG_TID, null, AMOUNT));
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(pgPaymentGateway.cancelPayment("TOSS", PG_TID, "고객 변심", AMOUNT)).thenThrow(new IllegalStateException("boom"));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
        verifyNotApplied();
        assertUnknownMarkerLogged();
    }

    @Test
    @DisplayName("이미 취소됨: PG 조회가 CANCELED면 기존 반영 경로(applyInNewTx, PG 취소 필요=true)로 DB를 취소하고 SUCCESS를 돌려준다")
    void cancelPayment_appliesWhenAlreadyCanceledAndLookupConfirms() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(pgPaymentGateway).lookupCancellation("TOSS", PG_ORDER_ID, PG_TID);
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(true));
    }

    @Test
    @DisplayName("결과 불명: PG 조회가 CANCELED면 DB를 취소하고 SUCCESS를 돌려준다")
    void cancelPayment_appliesWhenUnknownAndLookupConfirms() {
        givenTossTarget();
        givenPgCancel(failure("SYSTEM_ERROR", PgCancelFailure.UNKNOWN));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(true));
    }

    @Test
    @DisplayName("이미 취소됨: PG 조회가 NOT_CANCELED면 DB를 바꾸지 않고 PG_CANCEL_UNKNOWN 에러 로그를 남긴 뒤 CANCEL_FAILED를 돌려준다")
    void cancelPayment_failsWhenAlreadyCanceledButLookupNotCanceled() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.NOT_CANCELED, "DONE");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verifyNotApplied();
        assertUnknownMarkerLogged();
    }

    @Test
    @DisplayName("결과 불명: PG 조회도 UNKNOWN이면 DB를 바꾸지 않고 PG_CANCEL_UNKNOWN 에러 로그를 남긴 뒤 CANCEL_FAILED를 돌려준다")
    void cancelPayment_failsWhenLookupUnknown() {
        givenTossTarget();
        givenPgCancel(failure("PG_SERVER_ERROR", PgCancelFailure.UNKNOWN));
        givenLookup(PgCancelLookupStatus.UNKNOWN, "PG_SERVER_ERROR");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verifyNotApplied();
        assertUnknownMarkerLogged();
    }

    @Test
    @DisplayName("결과 불명: PG 조회가 예외로 끝나면 DB를 바꾸지 않고 PG_CANCEL_UNKNOWN 에러 로그를 남긴 뒤 CANCEL_FAILED를 돌려준다")
    void cancelPayment_failsWhenLookupThrows() {
        givenTossTarget();
        givenPgCancel(failure("SYSTEM_ERROR", PgCancelFailure.UNKNOWN));
        when(pgPaymentGateway.lookupCancellation("TOSS", PG_ORDER_ID, PG_TID)).thenThrow(new IllegalStateException("boom"));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verifyNotApplied();
        assertUnknownMarkerLogged();
    }

    @Test
    @DisplayName("결제 없음: PG가 NOT_FOUND면 조회하지 않고 PG_CANCEL_NOT_FOUND 에러 로그를 남긴 뒤 CANCEL_FAILED를 돌려준다")
    void cancelPayment_logsNotFoundMarker() {
        givenTossTarget();
        givenPgCancel(failure("NOT_FOUND_PAYMENT", PgCancelFailure.NOT_FOUND));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
        verifyNotApplied();
        assertThat(logCapture.events()).anyMatch(event -> event.getFormattedMessage()
            .contains("PG_CANCEL_NOT_FOUND") && event.getFormattedMessage().contains(PG_ORDER_ID));
    }

    @Test
    @DisplayName("주문번호 없음: 이미 취소됨이어도 조회할 키가 없으면 조회하지 않고 PG_CANCEL_UNKNOWN 에러 로그를 남긴 뒤 CANCEL_FAILED를 돌려준다")
    void cancelPayment_failsWithoutPgOrderId() {
        givenTarget(PaymentCancellationTarget.cancellable(true, PgProvider.TOSS, PG_TID, null, AMOUNT));
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
        verifyNotApplied();
        assertUnknownMarkerLogged();
    }

    @Test
    @DisplayName("조회 확인 후 재판정이 ALREADY_CANCELLED이고 결제도 취소 상태면 PG_DB_MISMATCH를 남기지 않는다")
    void cancelPayment_noMismatchWhenRecoveredAndPaymentCancelled() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");
        givenApplyReturns(PaymentCancelCode.ALREADY_CANCELLED);
        when(cancellationExecutor.isPaymentCancelledInNewTx(any(PaymentId.class))).thenReturn(true);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertNoMismatch();
        assertThat(logCapture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("조회 확인 후 DB 반영이 예외로 실패하면 PG_DB_MISMATCH를 남기고 예외를 그대로 던진다")
    void cancelPayment_logsMismatchWhenRecoveredApplyThrows() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");
        IllegalStateException failure = new IllegalStateException("db down");
        when(cancellationExecutor.applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), anyBoolean()))
            .thenThrow(failure);

        assertThatThrownBy(() -> cancel()).isSameAs(failure);

        assertThat(logCapture.events()).anyMatch(event -> event.getFormattedMessage()
            .contains("PG_DB_MISMATCH") && event.getFormattedMessage().contains("PG 조회로 취소 확인"));
        verify(cancellationExecutor, never()).releaseClaimInNewTx(any(PaymentId.class), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("실패 결과에 분류(failure)가 없으면 조회하지 않고 CANCEL_FAILED를 돌려준다")
    void cancelPayment_failsWhenFailureMissing() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(false, "X", "토스 메시지", null));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
        verifyNotApplied();
    }

    @Test
    @DisplayName("조회 확인 후 재판정이 ALREADY_PREPARING이면 'PG 조회로 취소 확인' 문구의 PG_DB_MISMATCH를 남긴다")
    void cancelPayment_logsMismatchWhenRecoveredAndOrderPreparing() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");
        givenApplyReturns(PaymentCancelCode.ALREADY_PREPARING);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_PREPARING);
        assertThat(logCapture.events()).anyMatch(event -> event.getFormattedMessage()
            .contains("PG_DB_MISMATCH") && event.getFormattedMessage().contains("PG 조회로 취소 확인"));
    }

    @Test
    @DisplayName("이미 취소됨이 조회로 정상 복구되면 ERROR 로그를 남기지 않는다")
    void cancelPayment_noErrorLogWhenRecovered() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");

        cancel();

        assertThat(logCapture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("PG 취소 성공 후 재판정이 ALREADY_CANCELLED이고 결제도 취소 상태면 PG_DB_MISMATCH를 남기지 않는다")
    void cancelPayment_noMismatchWhenPgCanceledAndPaymentCancelled() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(true, null, null, null));
        givenApplyReturns(PaymentCancelCode.ALREADY_CANCELLED);
        when(cancellationExecutor.isPaymentCancelledInNewTx(any(PaymentId.class))).thenReturn(true);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertNoMismatch();
        assertThat(logCapture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("PG 취소 성공 후 재판정이 ALREADY_PREPARING이면 PG_DB_MISMATCH를 남긴다")
    void cancelPayment_logsMismatchWhenPgCanceledAndOrderPreparing() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(true, null, null, null));
        givenApplyReturns(PaymentCancelCode.ALREADY_PREPARING);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_PREPARING);
        assertMismatch();
        verify(cancellationExecutor, never()).isPaymentCancelledInNewTx(any(PaymentId.class));
        verify(cancellationExecutor, never()).releaseClaimInNewTx(any(PaymentId.class), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("PG 취소 성공 후 재판정이 ALREADY_CANCELLED여도 결제가 완료 상태로 남아 있으면(주문만 취소) PG_DB_MISMATCH를 남긴다")
    void cancelPayment_logsMismatchWhenOnlyOrderCancelled() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(true, null, null, null));
        givenApplyReturns(PaymentCancelCode.ALREADY_CANCELLED);
        when(cancellationExecutor.isPaymentCancelledInNewTx(any(PaymentId.class))).thenReturn(false);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertMismatch();
    }

    @Test
    @DisplayName("조회 확인 후 재판정이 ALREADY_CANCELLED여도 결제가 완료 상태로 남아 있으면(주문만 취소) 'PG 조회로 취소 확인' 문구의 PG_DB_MISMATCH를 남긴다")
    void cancelPayment_logsMismatchWhenRecoveredAndOnlyOrderCancelled() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");
        givenApplyReturns(PaymentCancelCode.ALREADY_CANCELLED);
        when(cancellationExecutor.isPaymentCancelledInNewTx(any(PaymentId.class))).thenReturn(false);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertThat(logCapture.events()).anyMatch(event -> event.getFormattedMessage()
            .contains("PG_DB_MISMATCH") && event.getFormattedMessage().contains("PG 조회로 취소 확인"));
    }

    @Test
    @DisplayName("PG 취소 성공 후 재판정이 ALREADY_CANCELLED인데 결제 상태 확인이 예외로 끝나면 PG_DB_MISMATCH를 남긴다")
    void cancelPayment_logsMismatchWhenPaymentStatusCheckThrows() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(true, null, null, null));
        givenApplyReturns(PaymentCancelCode.ALREADY_CANCELLED);
        when(cancellationExecutor.isPaymentCancelledInNewTx(any(PaymentId.class)))
            .thenThrow(new IllegalStateException("db down"));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertMismatch();
    }

    @Test
    @DisplayName("취소: 현장결제·미승인 결제는 PG 지원 여부를 묻지도 않고 DB만 취소한다")
    void cancelPayment_skipsPgWhenNotRequired() {
        givenTarget(PaymentCancellationTarget.cancellable(false, null, null, null, AMOUNT));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(pgPaymentGateway, never()).supports(any());
        verify(pgPaymentGateway, never()).cancelPayment(any(), any(), any(), anyInt());
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(false));
    }

    @Test
    @DisplayName("취소: 사전 판정이 대기 결제였는데 반영 단계에서 승인 완료가 드러나 409가 나면 PG 취소를 부르지 않고 예외를 그대로 전한다")
    void cancelPayment_propagatesConflictWhenApprovedDuringCancel() {
        givenTarget(PaymentCancellationTarget.cancellable(false, PgProvider.TOSS, null, PG_ORDER_ID, AMOUNT));
        ApplicationException conflict = new ApplicationException(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);
        when(cancellationExecutor.applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(false)))
            .thenThrow(conflict);

        assertThatThrownBy(() -> cancel()).isSameAs(conflict);

        verify(pgPaymentGateway, never()).cancelPayment(any(), any(), any(), anyInt());
    }

    @Test
    @DisplayName("동시 취소: PG가 연속 요청으로 거절했고 조회가 아직 취소 전·결과 불명이면 DB를 바꾸지 않고 ERROR 없이 PAYMENT_CANCEL_UNCONFIRMED(409)로 거절한다")
    void cancelPayment_rejectsAsUnconfirmedWhenConcurrentRequestNotYetCanceled() {
        givenTossTarget();
        givenPgCancel(failure("FORBIDDEN_CONSECUTIVE_REQUEST", PgCancelFailure.CONCURRENT_REQUEST));

        for (PgCancelLookupStatus status : new PgCancelLookupStatus[] {PgCancelLookupStatus.NOT_CANCELED, PgCancelLookupStatus.UNKNOWN}) {
            givenLookup(status, "DONE");

            assertUnconfirmed();
        }

        verifyNotApplied();
        assertThat(logCapture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("동시 취소: PG가 연속 요청으로 거절했어도 조회가 CANCELED면 기존 반영 경로로 DB를 취소한다")
    void cancelPayment_appliesWhenConcurrentRequestAndLookupConfirms() {
        givenTossTarget();
        givenPgCancel(failure("FORBIDDEN_CONSECUTIVE_REQUEST", PgCancelFailure.CONCURRENT_REQUEST));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(true));
    }

    @Test
    @DisplayName("동시 취소: 조회 확인 후 반영 시점에 다른 요청이 먼저 취소를 반영했으면 PG_DB_MISMATCH 없이 ALREADY_CANCELLED를 돌려준다")
    void cancelPayment_returnsAlreadyCancelledWhenConcurrentWinnerAppliedFirst() {
        givenTossTarget();
        givenPgCancel(failure("FORBIDDEN_CONSECUTIVE_REQUEST", PgCancelFailure.CONCURRENT_REQUEST));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");
        givenApplyReturns(PaymentCancelCode.ALREADY_CANCELLED);
        when(cancellationExecutor.isPaymentCancelledInNewTx(PAYMENT_ID)).thenReturn(true);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        assertNoMismatch();
    }

    @Test
    @DisplayName("동시 취소: 조회가 예외로 끝나거나 주문번호가 없어도 CANCEL_FAILED가 아니라 PAYMENT_CANCEL_UNCONFIRMED(409)로 거절한다")
    void cancelPayment_rejectsAsUnconfirmedWhenConcurrentLookupUnavailable() {
        givenTossTarget();
        givenPgCancel(failure("FORBIDDEN_CONSECUTIVE_REQUEST", PgCancelFailure.CONCURRENT_REQUEST));
        when(pgPaymentGateway.lookupCancellation("TOSS", PG_ORDER_ID, PG_TID)).thenThrow(new IllegalStateException("boom"));

        assertUnconfirmed();
        verifyNotApplied();

        givenTarget(PaymentCancellationTarget.cancellable(true, PgProvider.TOSS, PG_TID, null, AMOUNT));

        assertUnconfirmed();
        verifyNotApplied();
    }

    @Test
    @DisplayName("동시 취소: 조회로 취소를 확인한 뒤 DB 반영이 예외로 실패하면 'PG 조회로 취소 확인' 문구의 PG_DB_MISMATCH를 남기고 예외를 던진다")
    void cancelPayment_logsRecoveredMismatchWhenConcurrentApplyThrows() {
        givenTossTarget();
        givenPgCancel(failure("FORBIDDEN_CONSECUTIVE_REQUEST", PgCancelFailure.CONCURRENT_REQUEST));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");
        when(cancellationExecutor.applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), anyBoolean()))
            .thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(this::cancel).isInstanceOf(IllegalStateException.class);
        assertThat(logCapture.events()).anyMatch(event -> event.getFormattedMessage().contains("PG_DB_MISMATCH")
            && event.getFormattedMessage().contains("PG 조회로 취소 확인"));
    }

    @Test
    @DisplayName("관리자 취소: 결제가 있으면 관리자 행위자로 PG 취소를 요청한 뒤 DB를 취소한다")
    void cancelByAdmin_cancelsPaymentWithPgWhenPaid() {
        when(cancellationExecutor.prepareByOrderInNewTx(ORDER_ID)).thenReturn(new AdminCancellationPlan(PAYMENT_ID));
        when(cancellationExecutor.prepareInNewTx(eq(PaymentCancellationActor.admin()), eq(PAYMENT_ID)))
            .thenReturn(PaymentCancellationTarget.cancellable(true, PgProvider.TOSS, PG_TID, PG_ORDER_ID, AMOUNT));
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(pgPaymentGateway.cancelPayment("TOSS", PG_TID, "관리자 주문 취소", AMOUNT))
            .thenReturn(new PgCancelResult(true, null, null, null));

        PaymentCancelCode result = processor.cancelByAdmin(ORDER_ID, "관리자 주문 취소");

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(pgPaymentGateway).cancelPayment("TOSS", PG_TID, "관리자 주문 취소", AMOUNT);
        verify(cancellationExecutor)
            .applyInNewTx(eq(PaymentCancellationActor.admin()), eq(PAYMENT_ID), eq("관리자 주문 취소"), eq(true));
        verify(cancellationExecutor, never()).cancelUnpaidInNewTx(any());
    }

    @Test
    @DisplayName("관리자 취소: 결제가 없거나 실패했으면 PG를 부르지 않고 미결제 취소로 처리한다")
    void cancelByAdmin_cancelsUnpaidWithoutPg() {
        when(cancellationExecutor.prepareByOrderInNewTx(ORDER_ID)).thenReturn(new AdminCancellationPlan(null));
        when(cancellationExecutor.cancelUnpaidInNewTx(ORDER_ID)).thenReturn(PaymentCancelCode.SUCCESS);

        PaymentCancelCode result = processor.cancelByAdmin(ORDER_ID, "관리자 주문 취소");

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(cancellationExecutor).cancelUnpaidInNewTx(ORDER_ID);
        verify(cancellationExecutor, never()).prepareInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class));
        verify(pgPaymentGateway, never()).cancelPayment(any(), any(), any(), anyInt());
        verifyNotApplied();
    }

    @Test
    @DisplayName("선점: PG 취소 전에 결제의 취소 차례를 선점하고, PG 취소가 성공하면 차례를 해제하지 않는다")
    void cancelPayment_claimsBeforePgAndKeepsClaimOnSuccess() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(true, null, null, null));

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(cancellationExecutor).claimInNewTx(eq(PAYMENT_ID), any(LocalDateTime.class));
        verify(cancellationExecutor, never()).releaseClaimInNewTx(any(PaymentId.class), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("선점: PG를 부르지 않는 취소는 차례를 선점하지 않는다")
    void cancelPayment_skipsClaimWhenPgNotRequired() {
        givenTarget(PaymentCancellationTarget.cancellable(false, null, null, null, AMOUNT));

        cancel();

        verify(cancellationExecutor, never()).claimInNewTx(any(PaymentId.class), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("선점 실패: 결제가 이미 취소 상태면 PG를 부르지 않고 ALREADY_CANCELLED를 돌려준다")
    void cancelPayment_returnsAlreadyCancelledWhenClaimTakenAndPaymentCancelled() {
        givenTossTarget();
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(cancellationExecutor.claimInNewTx(any(PaymentId.class), any(LocalDateTime.class))).thenReturn(Optional.empty());
        when(cancellationExecutor.isPaymentCancelledInNewTx(PAYMENT_ID)).thenReturn(true);

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.ALREADY_CANCELLED);
        verify(pgPaymentGateway, never()).cancelPayment(any(), any(), any(), anyInt());
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
        verifyNotApplied();
        assertThat(logCapture.events()).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    @Test
    @DisplayName("선점 실패: 다른 요청이 차례를 쥐고 있고 결제가 아직 취소 전이면 PG를 부르지 않고 PAYMENT_CANCEL_UNCONFIRMED(409)로 거절한다")
    void cancelPayment_rejectsAsUnconfirmedWhenClaimTaken() {
        givenTossTarget();
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(cancellationExecutor.claimInNewTx(any(PaymentId.class), any(LocalDateTime.class))).thenReturn(Optional.empty());
        when(cancellationExecutor.isPaymentCancelledInNewTx(PAYMENT_ID)).thenReturn(false);

        assertUnconfirmed();

        verify(pgPaymentGateway, never()).cancelPayment(any(), any(), any(), anyInt());
        verify(pgPaymentGateway, never()).lookupCancellation(any(), any(), any());
        verify(cancellationExecutor, never()).releaseClaimInNewTx(any(PaymentId.class), any(LocalDateTime.class));
        verifyNotApplied();
    }

    @Test
    @DisplayName("해제: PG가 확정 거절하면 CANCEL_FAILED와 함께 선점한 차례를 해제한다")
    void cancelPayment_releasesClaimWhenPgRejects() {
        givenTossTarget();
        givenPgCancel(failure("NOT_CANCELABLE_PAYMENT", PgCancelFailure.REJECTED));

        assertThat(cancel()).isEqualTo(PaymentCancelCode.CANCEL_FAILED);

        verify(cancellationExecutor).releaseClaimInNewTx(PAYMENT_ID, CLAIMED_UNTIL);
    }

    @Test
    @DisplayName("해제: PG 취소 결과가 불명이고 조회로 확인되지 않으면 CANCEL_FAILED와 함께 차례를 해제한다")
    void cancelPayment_releasesClaimWhenUnknownAndLookupNotCanceled() {
        givenTossTarget();
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(pgPaymentGateway.cancelPayment("TOSS", PG_TID, "고객 변심", AMOUNT)).thenThrow(new IllegalStateException("boom"));
        givenLookup(PgCancelLookupStatus.NOT_CANCELED, "DONE");

        assertThat(cancel()).isEqualTo(PaymentCancelCode.CANCEL_FAILED);

        verify(cancellationExecutor).releaseClaimInNewTx(PAYMENT_ID, CLAIMED_UNTIL);
    }

    @Test
    @DisplayName("해제: 연속 요청 거절 뒤 조회로 확인되지 않아 409로 거절할 때 차례를 해제한다")
    void cancelPayment_releasesClaimWhenConcurrentRequestUnconfirmed() {
        givenTossTarget();
        givenPgCancel(failure("FORBIDDEN_CONSECUTIVE_REQUEST", PgCancelFailure.CONCURRENT_REQUEST));
        givenLookup(PgCancelLookupStatus.NOT_CANCELED, "DONE");

        assertUnconfirmed();

        verify(cancellationExecutor).releaseClaimInNewTx(PAYMENT_ID, CLAIMED_UNTIL);
    }

    @Test
    @DisplayName("해제: PG 환불이 조회로 확인된 뒤에는 차례를 해제하지 않는다")
    void cancelPayment_keepsClaimWhenRecovered() {
        givenTossTarget();
        givenPgCancel(failure("ALREADY_CANCELED_PAYMENT", PgCancelFailure.ALREADY_CANCELED));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");

        assertThat(cancel()).isEqualTo(PaymentCancelCode.SUCCESS);

        verify(cancellationExecutor, never()).releaseClaimInNewTx(any(PaymentId.class), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("해제: 차례 해제가 예외로 실패해도 WARN만 남기고 원래 결과 CANCEL_FAILED를 돌려준다")
    void cancelPayment_returnsOriginalResultWhenReleaseThrows() {
        givenTossTarget();
        givenPgCancel(failure("NOT_CANCELABLE_PAYMENT", PgCancelFailure.REJECTED));
        doThrow(new IllegalStateException("db down"))
            .when(cancellationExecutor).releaseClaimInNewTx(PAYMENT_ID, CLAIMED_UNTIL);

        assertThat(cancel()).isEqualTo(PaymentCancelCode.CANCEL_FAILED);

        assertThat(logCapture.events()).anyMatch(event -> event.getLevel() == Level.WARN
            && event.getFormattedMessage().contains("차례 해제 실패"));
    }

    @Test
    @DisplayName("refundableAmount: PG 취소 요청에 결제 금액을 환불 가능 잔액 조건으로 함께 보낸다")
    void cancelPayment_sendsPaymentAmountAsRefundableAmount() {
        givenTossTarget();
        givenPgCancel(new PgCancelResult(true, null, null, null));

        cancel();

        verify(pgPaymentGateway).cancelPayment("TOSS", PG_TID, "고객 변심", AMOUNT);
    }

    @Test
    @DisplayName("잔액 불일치: PG가 BALANCE_MISMATCH로 거절해도 조회가 CANCELED면 반영하고 SUCCESS를 돌려준다")
    void cancelPayment_appliesWhenBalanceMismatchAndLookupConfirms() {
        givenTossTarget();
        givenPgCancel(failure("NOT_MATCHES_REFUNDABLE_AMOUNT", PgCancelFailure.BALANCE_MISMATCH));
        givenLookup(PgCancelLookupStatus.CANCELED, "CANCELED");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.SUCCESS);
        verify(pgPaymentGateway).lookupCancellation("TOSS", PG_ORDER_ID, PG_TID);
        verify(cancellationExecutor).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), eq(true));
        verify(cancellationExecutor, never()).releaseClaimInNewTx(any(PaymentId.class), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("잔액 불일치: 조회로 전액 취소가 확인되지 않으면 PG_CANCEL_UNKNOWN을 남기고 CANCEL_FAILED와 함께 차례를 해제한다")
    void cancelPayment_failsWhenBalanceMismatchAndLookupNotCanceled() {
        givenTossTarget();
        givenPgCancel(failure("NOT_MATCHES_REFUNDABLE_AMOUNT", PgCancelFailure.BALANCE_MISMATCH));
        givenLookup(PgCancelLookupStatus.NOT_CANCELED, "PARTIAL_CANCELED");

        PaymentCancelCode result = cancel();

        assertThat(result).isEqualTo(PaymentCancelCode.CANCEL_FAILED);
        verifyNotApplied();
        assertUnknownMarkerLogged();
        verify(cancellationExecutor).releaseClaimInNewTx(PAYMENT_ID, CLAIMED_UNTIL);
    }

    private void givenTossTarget() {
        givenTarget(PaymentCancellationTarget.cancellable(true, PgProvider.TOSS, PG_TID, PG_ORDER_ID, AMOUNT));
    }

    private void givenTarget(PaymentCancellationTarget target) {
        when(cancellationExecutor.prepareInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class))).thenReturn(target);
    }

    private void givenPgCancel(PgCancelResult cancelResult) {
        when(pgPaymentGateway.supports("TOSS")).thenReturn(true);
        when(pgPaymentGateway.cancelPayment("TOSS", PG_TID, "고객 변심", AMOUNT)).thenReturn(cancelResult);
    }

    private void givenLookup(PgCancelLookupStatus status, String pgStatus) {
        when(pgPaymentGateway.lookupCancellation("TOSS", PG_ORDER_ID, PG_TID))
            .thenReturn(new PgCancelLookupResult(status, pgStatus));
    }

    private void givenApplyReturns(PaymentCancelCode cancelCode) {
        when(cancellationExecutor.applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), anyBoolean()))
            .thenReturn(cancelCode);
    }

    private void assertUnknownMarkerLogged() {
        assertThat(logCapture.events()).anyMatch(event -> event.getLevel() == Level.ERROR
            && event.getFormattedMessage().contains("PG_CANCEL_UNKNOWN")
            && event.getFormattedMessage().contains(PG_TID));
    }

    private void assertUnconfirmed() {
        assertThatThrownBy(this::cancel)
            .isInstanceOf(ApplicationException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.PAYMENT_CANCEL_UNCONFIRMED);
    }

    private void verifyNotApplied() {
        verify(cancellationExecutor, never()).applyInNewTx(any(PaymentCancellationActor.class), any(PaymentId.class), anyString(), anyBoolean());
    }

    private void assertMismatch() {
        assertThat(logCapture.events()).anyMatch(event -> event.getFormattedMessage().contains("PG_DB_MISMATCH"));
    }

    private void assertNoMismatch() {
        assertThat(logCapture.events()).noneMatch(event -> event.getFormattedMessage().contains("PG_DB_MISMATCH"));
    }

    private static PgCancelResult failure(String errorCode, PgCancelFailure failure) {
        return new PgCancelResult(false, errorCode, "토스 메시지", failure);
    }

    private PaymentCancelCode cancel() {
        return processor.cancel(MEMBER, PAYMENT_ID, "고객 변심");
    }
}
