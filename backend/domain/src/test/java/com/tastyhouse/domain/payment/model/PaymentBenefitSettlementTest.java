package com.tastyhouse.domain.payment.model;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.coupon.vo.MemberCouponId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.vo.PaymentId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentBenefitSettlementTest {

    private static final PaymentId PAYMENT_ID = PaymentId.of(1L);
    private static final MemberId MEMBER_ID = MemberId.of(2L);
    private static final MemberCouponId MEMBER_COUPON_ID = MemberCouponId.of(3L);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    @Test
    @DisplayName("취소 정산은 PENDING으로 생성되고 쿠폰·사용 포인트·적립 포인트 스냅샷을 담는다")
    void createCancellation_createsPendingSnapshot() {
        PaymentBenefitSettlement settlement =
            PaymentBenefitSettlement.createCancellation(PAYMENT_ID, MEMBER_ID, MEMBER_COUPON_ID, 500, 300);

        assertThat(settlement.getId()).isNull();
        assertThat(settlement.getPaymentId()).isEqualTo(PAYMENT_ID);
        assertThat(settlement.getSettlementType()).isEqualTo(PaymentBenefitSettlementType.CANCELLATION);
        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.PENDING);
        assertThat(settlement.isPending()).isTrue();
        assertThat(settlement.getMemberId()).isEqualTo(MEMBER_ID);
        assertThat(settlement.getMemberCouponId()).isEqualTo(MEMBER_COUPON_ID);
        assertThat(settlement.getUsedPoint()).isEqualTo(500);
        assertThat(settlement.getEarnedPoint()).isEqualTo(300);
        assertThat(settlement.getSettledAt()).isNull();
    }

    @Test
    @DisplayName("현장 적립 정산은 PENDING으로 생성되고 쿠폰 없이 적립 포인트만 담는다")
    void createOnSiteEarn_createsPendingSnapshot() {
        PaymentBenefitSettlement settlement = PaymentBenefitSettlement.createOnSiteEarn(PAYMENT_ID, MEMBER_ID, 2100);

        assertThat(settlement.getSettlementType()).isEqualTo(PaymentBenefitSettlementType.ON_SITE_EARN);
        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.PENDING);
        assertThat(settlement.getMemberCouponId()).isNull();
        assertThat(settlement.getUsedPoint()).isZero();
        assertThat(settlement.getEarnedPoint()).isEqualTo(2100);
    }

    @Test
    @DisplayName("complete는 PENDING을 COMPLETED로 바꾸고 정산 시각을 남긴다")
    void complete_transitionsToCompleted() {
        PaymentBenefitSettlement settlement = PaymentBenefitSettlement.createOnSiteEarn(PAYMENT_ID, MEMBER_ID, 2100);

        settlement.complete(NOW);

        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.COMPLETED);
        assertThat(settlement.getSettledAt()).isEqualTo(NOW);
        assertThat(settlement.isPending()).isFalse();
    }

    @Test
    @DisplayName("voidEarn은 현장 적립 정산을 VOIDED로 바꾸고 정산 시각을 남긴다")
    void voidEarn_transitionsOnSiteEarnToVoided() {
        PaymentBenefitSettlement settlement = PaymentBenefitSettlement.createOnSiteEarn(PAYMENT_ID, MEMBER_ID, 2100);

        settlement.voidEarn(NOW);

        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.VOIDED);
        assertThat(settlement.getSettledAt()).isEqualTo(NOW);
    }

    @Test
    @DisplayName("PENDING이 아닌 정산에 complete·voidEarn을 호출하면 PAYMENT_BENEFIT_SETTLEMENT_NOT_PENDING으로 거절한다")
    void transitions_rejectNonPending() {
        PaymentBenefitSettlement completed = reconstitute(PaymentBenefitSettlementType.ON_SITE_EARN, PaymentBenefitSettlementStatus.COMPLETED);
        PaymentBenefitSettlement voided = reconstitute(PaymentBenefitSettlementType.ON_SITE_EARN, PaymentBenefitSettlementStatus.VOIDED);

        assertThatThrownBy(() -> completed.complete(NOW))
            .isInstanceOf(DomainException.class)
            .satisfies(e -> assertThat(((DomainException) e).getErrorCode())
                .isEqualTo(DomainErrorCode.PAYMENT_BENEFIT_SETTLEMENT_NOT_PENDING));
        assertThatThrownBy(() -> voided.voidEarn(NOW))
            .isInstanceOf(DomainException.class)
            .satisfies(e -> assertThat(((DomainException) e).getErrorCode())
                .isEqualTo(DomainErrorCode.PAYMENT_BENEFIT_SETTLEMENT_NOT_PENDING));
        assertThat(completed.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.COMPLETED);
        assertThat(voided.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.VOIDED);
    }

    @Test
    @DisplayName("voidEarn은 현장 적립 정산만 허용하고 취소 정산에 호출하면 상태를 바꾸지 않고 거절한다")
    void voidEarn_rejectsCancellation() {
        PaymentBenefitSettlement settlement =
            PaymentBenefitSettlement.createCancellation(PAYMENT_ID, MEMBER_ID, null, 0, 0);

        assertThatThrownBy(() -> settlement.voidEarn(NOW))
            .isInstanceOf(DomainException.class)
            .satisfies(e -> assertThat(((DomainException) e).getErrorCode())
                .isEqualTo(DomainErrorCode.PAYMENT_BENEFIT_SETTLEMENT_NOT_PENDING));
        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.PENDING);
        assertThat(settlement.getSettledAt()).isNull();
    }

    private static PaymentBenefitSettlement reconstitute(
        PaymentBenefitSettlementType type, PaymentBenefitSettlementStatus status
    ) {
        return PaymentBenefitSettlement.reconstitute(
            10L, PAYMENT_ID, type, status, MEMBER_ID, null, 0, 2100, NOW.minusHours(1), NOW.minusHours(2)
        );
    }
}
