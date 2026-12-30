package com.tastyhouse.application.reservation.service;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.reservation.model.Reservation;
import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.reservation.port.out.write.ReservationLoadPort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSavePort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSlotLoadPort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSlotSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

@Service
class ReservationReleaseService {

    private final ReservationLoadPort reservationLoadPort;
    private final ReservationSavePort reservationSavePort;
    private final ReservationSlotLoadPort slotLoadPort;
    private final ReservationSlotSavePort slotSavePort;

    public ReservationReleaseService(
        ReservationLoadPort reservationLoadPort,
        ReservationSavePort reservationSavePort,
        ReservationSlotLoadPort slotLoadPort,
        ReservationSlotSavePort slotSavePort
    ) {
        this.reservationLoadPort = reservationLoadPort;
        this.reservationSavePort = reservationSavePort;
        this.slotLoadPort = slotLoadPort;
        this.slotSavePort = slotSavePort;
    }

    public void cancelByMember(ReservationId reservationId, MemberId memberId) {
        Reservation reservation = getReservation(reservationId);
        reservation.validateOwnership(memberId);
        reservation.cancel();
        reservationSavePort.save(reservation);
        releaseSlot(reservation);
    }

    public void rejectByShop(ReservationId reservationId, ShopId shopId) {
        Reservation reservation = getReservation(reservationId);
        if (!reservation.belongsTo(shopId)) {
            throw new ResourceNotFoundException(ApplicationErrorCode.RESERVATION_NOT_FOUND);
        }
        reservation.reject();
        reservationSavePort.save(reservation);
        releaseSlot(reservation);
    }

    private Reservation getReservation(ReservationId reservationId) {
        return reservationLoadPort.findByIdForUpdate(reservationId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.RESERVATION_NOT_FOUND));
    }

    private void releaseSlot(Reservation reservation) {
        slotLoadPort
            .findByShopAndDateAndTime(
                reservation.getShopId(),
                reservation.getReservationDate(),
                reservation.getReservationTime()
            )
            .ifPresent(slot -> {
                slot.release();
                slotSavePort.save(slot);
            });
    }
}
