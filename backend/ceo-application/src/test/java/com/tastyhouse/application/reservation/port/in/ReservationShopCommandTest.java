package com.tastyhouse.application.reservation.port.in;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReservationShopCommandTest {

    @Test
    @DisplayName("승인 Command는 점주·가게·예약 ID 중 하나라도 null이면 INVALID_INPUT으로 거부한다")
    void confirmCommandRejectsNull() {
        assertInvalid(() -> ReservationConfirmCommand.of(null, 10L, 100L));
        assertInvalid(() -> ReservationConfirmCommand.of(7L, null, 100L));
        assertInvalid(() -> ReservationConfirmCommand.of(7L, 10L, null));
    }

    @Test
    @DisplayName("거절 Command는 점주·가게·예약 ID 중 하나라도 null이면 INVALID_INPUT으로 거부한다")
    void rejectCommandRejectsNull() {
        assertInvalid(() -> ReservationRejectCommand.of(null, 10L, 100L));
        assertInvalid(() -> ReservationRejectCommand.of(7L, null, 100L));
        assertInvalid(() -> ReservationRejectCommand.of(7L, 10L, null));
    }

    @Test
    @DisplayName("방문 완료 Command는 점주·가게·예약 ID 중 하나라도 null이면 INVALID_INPUT으로 거부한다")
    void completeCommandRejectsNull() {
        assertInvalid(() -> ReservationCompleteCommand.of(null, 10L, 100L));
        assertInvalid(() -> ReservationCompleteCommand.of(7L, null, 100L));
        assertInvalid(() -> ReservationCompleteCommand.of(7L, 10L, null));
    }

    private void assertInvalid(Runnable creation) {
        assertThatThrownBy(creation::run)
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.INVALID_INPUT);
    }
}
