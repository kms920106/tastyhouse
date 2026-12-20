package com.tastyhouse.batch.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import com.tastyhouse.application.order.port.in.CancelAbandonedOrderUseCase;
import com.tastyhouse.application.order.port.in.CancelAbandonedOrdersUseCase;
import com.tastyhouse.application.payment.port.in.ReconcileUnconfirmedPaymentsUseCase;
import com.tastyhouse.application.payment.port.in.RetryPaymentBenefitSettlementsUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;

class ContextBootIntegrationTest extends IntegrationTestSupport {

    @Autowired
    private ApplicationContext context;

    @Test
    @DisplayName("B0 batch 컨텍스트가 실제 schema.sql과 ddl-auto validate로 기동하고 결제·주문 잡 UseCase 빈 4개를 얻을 수 있다")
    void contextBootsWithPaymentAndOrderJobs() {
        assertThat(context.getBean(CancelAbandonedOrdersUseCase.class)).isNotNull();
        assertThat(context.getBean(CancelAbandonedOrderUseCase.class)).isNotNull();
        assertThat(context.getBean(ReconcileUnconfirmedPaymentsUseCase.class)).isNotNull();
        assertThat(context.getBean(RetryPaymentBenefitSettlementsUseCase.class)).isNotNull();
    }
}
