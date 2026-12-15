package com.tastyhouse.application.reservation.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.reservation.port.in.ReservationRejectCommand;
import com.tastyhouse.application.reservation.port.in.ReservationRejectUseCase;
import com.tastyhouse.application.shop.service.ShopOwnershipValidator;

@Service
@Transactional
class ReservationRejectService implements ReservationRejectUseCase {

    private final ShopOwnershipValidator shopOwnershipValidator;
    private final ReservationReleaseService reservationReleaseService;

    public ReservationRejectService(
        ShopOwnershipValidator shopOwnershipValidator,
        ReservationReleaseService reservationReleaseService
    ) {
        this.shopOwnershipValidator = shopOwnershipValidator;
        this.reservationReleaseService = reservationReleaseService;
    }

    @Override
    public void rejectReservation(ReservationRejectCommand command) {
        shopOwnershipValidator.validateOwnership(command.ceoId(), command.shopId());

        ShopId shopId = ShopId.of(command.shopId());
        ReservationId reservationId = ReservationId.of(command.reservationId());
        reservationReleaseService.rejectByShop(reservationId, shopId);
    }
}
