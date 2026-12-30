package com.tastyhouse.application.reservation.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.reservation.model.Reservation;
import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.reservation.port.in.ReservationCompleteCommand;
import com.tastyhouse.application.reservation.port.in.ReservationCompleteUseCase;
import com.tastyhouse.application.reservation.port.out.write.ReservationLoadPort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.service.ShopOwnershipValidator;

@Service
@Transactional
class ReservationCompleteService implements ReservationCompleteUseCase {

    private final ShopOwnershipValidator shopOwnershipValidator;
    private final ReservationLoadPort reservationLoadPort;
    private final ReservationSavePort reservationSavePort;

    public ReservationCompleteService(
        ShopOwnershipValidator shopOwnershipValidator,
        ReservationLoadPort reservationLoadPort,
        ReservationSavePort reservationSavePort
    ) {
        this.shopOwnershipValidator = shopOwnershipValidator;
        this.reservationLoadPort = reservationLoadPort;
        this.reservationSavePort = reservationSavePort;
    }

    @Override
    public void completeReservation(ReservationCompleteCommand command) {
        shopOwnershipValidator.validateOwnership(command.ceoId(), command.shopId());

        ShopId shopId = ShopId.of(command.shopId());
        ReservationId reservationId = ReservationId.of(command.reservationId());
        Reservation reservation = getShopReservation(reservationId, shopId);
        reservation.complete();
        reservationSavePort.save(reservation);
    }

    private Reservation getShopReservation(ReservationId reservationId, ShopId shopId) {
        Reservation reservation = reservationLoadPort.findByIdForUpdate(reservationId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.RESERVATION_NOT_FOUND));
        if (!reservation.belongsTo(shopId)) {
            throw new ResourceNotFoundException(ApplicationErrorCode.RESERVATION_NOT_FOUND);
        }
        return reservation;
    }
}
