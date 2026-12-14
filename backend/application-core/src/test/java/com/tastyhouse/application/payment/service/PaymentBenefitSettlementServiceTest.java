package com.tastyhouse.application.payment.service;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlement;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementStatus;
import com.tastyhouse.domain.payment.model.PaymentBenefitSettlementType;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementLoadPort;
import com.tastyhouse.application.payment.port.out.write.PaymentBenefitSettlementSavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentBenefitSettlementServiceTest {

    private static final PaymentId PAYMENT_ID = PaymentId.of(1L);
    private static final MemberId MEMBER_ID = MemberId.of(2L);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 10, 0);

    private final PaymentBenefitSettlementLoadPort loadPort = mock(PaymentBenefitSettlementLoadPort.class);
    private final PaymentBenefitSettlementSavePort savePort = mock(PaymentBenefitSettlementSavePort.class);
    private final PaymentBenefitSettlementService service = new PaymentBenefitSettlementService(loadPort, savePort);

    @Test
    @DisplayName("register는 정산 행을 그대로 저장한다")
    void register_savesSettlement() {
        PaymentBenefitSettlement settlement = PaymentBenefitSettlement.createOnSiteEarn(PAYMENT_ID, MEMBER_ID, 2100);

        service.register(settlement);

        verify(savePort).save(settlement);
    }

    @Test
    @DisplayName("lockPending은 잠금 조회한 행이 PENDING일 때만 돌려준다")
    void lockPending_returnsOnlyPending() {
        PaymentBenefitSettlement pending = settlement(PaymentBenefitSettlementStatus.PENDING);
        when(loadPort.findByPaymentIdAndTypeForUpdate(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN))
            .thenReturn(Optional.of(pending));

        assertThat(service.lockPending(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN)).contains(pending);
    }

    @Test
    @DisplayName("lockPending은 이미 완료·무효 처리됐거나 행이 없으면 빈 값을 돌려준다(멱등)")
    void lockPending_returnsEmptyWhenSettledOrMissing() {
        when(loadPort.findByPaymentIdAndTypeForUpdate(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN))
            .thenReturn(Optional.of(settlement(PaymentBenefitSettlementStatus.COMPLETED)));
        when(loadPort.findByPaymentIdAndTypeForUpdate(PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION))
            .thenReturn(Optional.empty());

        assertThat(service.lockPending(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN)).isEmpty();
        assertThat(service.lockPending(PAYMENT_ID, PaymentBenefitSettlementType.CANCELLATION)).isEmpty();
    }

    @Test
    @DisplayName("lock은 상태와 관계없이 잠금 조회한 행을 돌려준다")
    void lock_returnsRegardlessOfStatus() {
        PaymentBenefitSettlement completed = settlement(PaymentBenefitSettlementStatus.COMPLETED);
        when(loadPort.findByPaymentIdAndTypeForUpdate(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN))
            .thenReturn(Optional.of(completed));

        assertThat(service.lock(PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN)).contains(completed);
    }

    @Test
    @DisplayName("complete는 COMPLETED로 전이한 뒤 저장한다")
    void complete_transitionsAndSaves() {
        PaymentBenefitSettlement settlement = settlement(PaymentBenefitSettlementStatus.PENDING);

        service.complete(settlement, NOW);

        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.COMPLETED);
        assertThat(settlement.getSettledAt()).isEqualTo(NOW);
        verify(savePort).save(settlement);
    }

    @Test
    @DisplayName("voidEarn은 VOIDED로 전이한 뒤 저장한다")
    void voidEarn_transitionsAndSaves() {
        PaymentBenefitSettlement settlement = settlement(PaymentBenefitSettlementStatus.PENDING);

        service.voidEarn(settlement, NOW);

        assertThat(settlement.getStatus()).isEqualTo(PaymentBenefitSettlementStatus.VOIDED);
        verify(savePort).save(settlement);
    }

    private static PaymentBenefitSettlement settlement(PaymentBenefitSettlementStatus status) {
        return PaymentBenefitSettlement.reconstitute(
            10L, PAYMENT_ID, PaymentBenefitSettlementType.ON_SITE_EARN, status, MEMBER_ID, null, 0, 2100,
            null, NOW.minusHours(1)
        );
    }
}
