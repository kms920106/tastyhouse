package com.tastyhouse.application.payment.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.domain.payment.vo.PaymentId;
import com.tastyhouse.application.payment.port.in.PaymentCancelCommand;
import com.tastyhouse.application.payment.port.out.PaymentCancelResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaymentCancelServiceTest {

    @Test
    @DisplayName("회원 결제 취소: 요청 회원을 행위자로 결제 취소 흐름에 위임하고 결과 코드와 메시지를 감싸 돌려준다")
    void cancelPayment_delegatesWithMemberActor() {
        PaymentCancellationProcessor processor = mock(PaymentCancellationProcessor.class);
        when(processor.cancel(PaymentCancellationActor.member(MemberId.of(7L)), PaymentId.of(200L), "고객 변심"))
            .thenReturn(PaymentCancelCode.ALREADY_PREPARING);
        PaymentCancelService service = new PaymentCancelService(processor);

        PaymentCancelResult result = service.cancelPayment(new PaymentCancelCommand(7L, 200L, "고객 변심"));

        assertThat(result.cancelCode()).isEqualTo(PaymentCancelCode.ALREADY_PREPARING.name());
        assertThat(result.message()).isEqualTo(PaymentCancelCode.ALREADY_PREPARING.getMessage());
    }
}
