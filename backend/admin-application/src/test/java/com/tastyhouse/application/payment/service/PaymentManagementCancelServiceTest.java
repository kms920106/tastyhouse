package com.tastyhouse.application.payment.service;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.domain.payment.model.PaymentCancelCode;
import com.tastyhouse.application.payment.port.in.PaymentManagementCancelCommand;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PaymentManagementCancelServiceTest {

    private static final OrderId ORDER_ID = OrderId.of(100L);

    private final PaymentCancellationProcessor processor = mock(PaymentCancellationProcessor.class);
    private final PaymentManagementCancelService service = new PaymentManagementCancelService(processor);

    @Test
    @DisplayName("관리자 취소 성공: 주문 기준으로 결제 취소 흐름에 '관리자 주문 취소' 사유로 위임하고 예외 없이 끝난다")
    void cancelByOrder_returnsOnSuccess() {
        when(processor.cancelByAdmin(ORDER_ID, "관리자 주문 취소")).thenReturn(PaymentCancelCode.SUCCESS);

        assertThatCode(() -> service.cancelByOrder(PaymentManagementCancelCommand.of(100L))).doesNotThrowAnyException();

        verify(processor).cancelByAdmin(ORDER_ID, "관리자 주문 취소");
    }

    @Test
    @DisplayName("PG 취소 실패: ORDER_PAYMENT_CANCEL_FAILED(502)로 번역한다")
    void cancelByOrder_translatesCancelFailed() {
        when(processor.cancelByAdmin(ORDER_ID, "관리자 주문 취소")).thenReturn(PaymentCancelCode.CANCEL_FAILED);

        assertThatThrownBy(() -> service.cancelByOrder(PaymentManagementCancelCommand.of(100L)))
            .isInstanceOf(ApplicationException.class)
            .extracting("errorCode")
            .isEqualTo(AdminErrorCode.ORDER_PAYMENT_CANCEL_FAILED);
    }

    @Test
    @DisplayName("반영 시점 상태 변경: 준비 중·이미 취소·완료는 ORDER_CANCEL_CONFLICT(409)로 번역하고 메시지는 거절 사유 문구로 덮는다")
    void cancelByOrder_translatesConflicts() {
        for (PaymentCancelCode code : new PaymentCancelCode[] {
            PaymentCancelCode.ALREADY_PREPARING, PaymentCancelCode.ALREADY_CANCELLED, PaymentCancelCode.ORDER_COMPLETED
        }) {
            when(processor.cancelByAdmin(ORDER_ID, "관리자 주문 취소")).thenReturn(code);

            assertThatThrownBy(() -> service.cancelByOrder(PaymentManagementCancelCommand.of(100L)))
                .isInstanceOf(ApplicationException.class)
                .hasMessage(code.getMessage())
                .extracting("errorCode")
                .isEqualTo(AdminErrorCode.ORDER_CANCEL_CONFLICT);
        }
    }

    @Test
    @DisplayName("트랜잭션 경계: 클래스와 메서드 어디에도 @Transactional이 없어 PG 왕복이 DB 트랜잭션 밖에서 일어난다")
    void hasNoTransactionalAnnotation() {
        assertThat(PaymentManagementCancelService.class.isAnnotationPresent(Transactional.class)).isFalse();
        assertThat(Arrays.stream(PaymentManagementCancelService.class.getDeclaredMethods())
            .noneMatch(method -> method.isAnnotationPresent(Transactional.class))).isTrue();
    }

    @Test
    @DisplayName("Command: 주문 식별자가 없으면 INVALID_INPUT으로 거절한다")
    void command_rejectsNullOrderId() {
        assertThatThrownBy(() -> PaymentManagementCancelCommand.of(null))
            .isInstanceOf(ApplicationException.class);
    }
}
