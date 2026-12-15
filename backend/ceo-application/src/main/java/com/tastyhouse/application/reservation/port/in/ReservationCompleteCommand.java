package com.tastyhouse.application.reservation.port.in;

import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;

public record ReservationCompleteCommand(
    Long ceoId,
    Long shopId,
    Long reservationId
) {

    public ReservationCompleteCommand {
        if (ceoId == null || shopId == null || reservationId == null) {
            throw new ApplicationException(ApplicationErrorCode.INVALID_INPUT);
        }
    }

    public static ReservationCompleteCommand of(Long ceoId, Long shopId, Long reservationId) {
        return new ReservationCompleteCommand(ceoId, shopId, reservationId);
    }
}
