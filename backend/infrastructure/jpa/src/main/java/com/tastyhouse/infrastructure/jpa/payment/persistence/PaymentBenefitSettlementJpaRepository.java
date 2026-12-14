package com.tastyhouse.infrastructure.jpa.payment.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

interface PaymentBenefitSettlementJpaRepository extends JpaRepository<PaymentBenefitSettlementJpaEntity, Long> {
}
