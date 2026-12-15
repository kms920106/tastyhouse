package com.tastyhouse.application.reservation.port.in;

import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

public record ReservationConfirmCommand(
    Long ceoId,
    Long shopId,
    Long reservationId
) {

    public ReservationConfirmCommand {
        if (ceoId == null || shopId == null || reservationId == null) {
            throw new ApplicationException(ApplicationErrorCode.INVALID_INPUT);
        }
    }

    public static ReservationConfirmCommand of(Long ceoId, Long shopId, Long reservationId) {
        return new ReservationConfirmCommand(ceoId, shopId, reservationId);
    }
}
