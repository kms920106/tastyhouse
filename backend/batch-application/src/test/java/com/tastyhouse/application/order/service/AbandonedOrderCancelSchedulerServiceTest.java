package com.tastyhouse.application.order.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.tastyhouse.domain.order.vo.OrderId;
import com.tastyhouse.application.order.port.in.CancelAbandonedOrderUseCase;
import com.tastyhouse.application.order.port.out.write.OrderLoadPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AbandonedOrderCancelSchedulerServiceTest {

    private final OrderLoadPort orderLoadPort = mock(OrderLoadPort.class);
    private final CancelAbandonedOrderUseCase cancelAbandonedOrderUseCase = mock(CancelAbandonedOrderUseCase.class);

    private final AbandonedOrderCancelSchedulerService service =
        new AbandonedOrderCancelSchedulerService(orderLoadPort, cancelAbandonedOrderUseCase);

    @Test
    @DisplayName("60분 이전에 만든 주문을 최대 100건 조회한다")
    void queriesOrdersOlderThanSixtyMinutes() {
        when(orderLoadPort.findAllAbandonedPendingIds(any(), eq(100))).thenReturn(List.of());
        LocalDateTime expected = LocalDateTime.now().minusMinutes(60);

        service.cancelAbandonedOrders();

        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(orderLoadPort).findAllAbandonedPendingIds(captor.capture(), eq(100));
        assertThat(captor.getValue()).isCloseTo(expected, within(5, ChronoUnit.SECONDS));
        verifyNoInteractions(cancelAbandonedOrderUseCase);
    }

    @Test
    @DisplayName("한 건에서 예외가 나도 나머지 건을 계속 처리한다")
    void continuesAfterFailure() {
        when(orderLoadPort.findAllAbandonedPendingIds(any(), eq(100)))
            .thenReturn(List.of(OrderId.of(1L), OrderId.of(2L), OrderId.of(3L)));
        when(cancelAbandonedOrderUseCase.cancelAbandonedOrder(1L)).thenReturn(true);
        when(cancelAbandonedOrderUseCase.cancelAbandonedOrder(2L)).thenThrow(new IllegalStateException("실패"));
        when(cancelAbandonedOrderUseCase.cancelAbandonedOrder(3L)).thenReturn(false);

        assertThatCode(service::cancelAbandonedOrders).doesNotThrowAnyException();

        verify(cancelAbandonedOrderUseCase).cancelAbandonedOrder(1L);
        verify(cancelAbandonedOrderUseCase).cancelAbandonedOrder(2L);
        verify(cancelAbandonedOrderUseCase).cancelAbandonedOrder(3L);
    }
}
