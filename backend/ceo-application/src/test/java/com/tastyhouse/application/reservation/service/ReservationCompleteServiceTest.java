package com.tastyhouse.application.reservation.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.reservation.model.Reservation;
import com.tastyhouse.domain.reservation.model.ReservationStatus;
import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.reservation.port.in.ReservationCompleteCommand;
import com.tastyhouse.application.reservation.port.out.write.ReservationLoadPort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shop.service.ShopOwnershipValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReservationCompleteServiceTest {

    private static final Long CEO_ID = 7L;
    private static final Long SHOP_ID = 10L;
    private static final Long RESERVATION_ID = 100L;

    private ShopOwnershipValidator shopOwnershipValidator;
    private ReservationLoadPort reservationLoadPort;
    private ReservationSavePort reservationSavePort;
    private ReservationCompleteService service;

    @BeforeEach
    void setUp() {
        shopOwnershipValidator = mock(ShopOwnershipValidator.class);
        reservationLoadPort = mock(ReservationLoadPort.class);
        reservationSavePort = mock(ReservationSavePort.class);
        service = new ReservationCompleteService(shopOwnershipValidator, reservationLoadPort, reservationSavePort);
    }

    @Test
    @DisplayName("소유한 가게의 CONFIRMED 예약을 방문 완료 처리하면 COMPLETED로 전이하고 저장한다")
    void transitionsOwnedShopReservation() {
        Reservation reservation = reservation(SHOP_ID, ReservationStatus.CONFIRMED);
        when(reservationLoadPort.findByIdForUpdate(ReservationId.of(RESERVATION_ID))).thenReturn(Optional.of(reservation));

        service.completeReservation(command());

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.COMPLETED);
        verify(shopOwnershipValidator).validateOwnership(CEO_ID, SHOP_ID);
        verify(reservationLoadPort).findByIdForUpdate(ReservationId.of(RESERVATION_ID));
        verify(reservationSavePort).save(reservation);
    }

    @Test
    @DisplayName("소유한 가게가 아니면 가게 접근 거부를 그대로 전파하고 예약을 조회·저장하지 않는다")
    void rejectsShopNotOwnedByCeo() {
        when(shopOwnershipValidator.validateOwnership(CEO_ID, SHOP_ID))
            .thenThrow(new ApplicationException(ApplicationErrorCode.SHOP_ACCESS_DENIED));

        assertThatThrownBy(() -> service.completeReservation(command()))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.SHOP_ACCESS_DENIED);

        verifyNoInteractions(reservationLoadPort, reservationSavePort);
    }

    @Test
    @DisplayName("예약이 없으면 RESERVATION_NOT_FOUND를 던진다")
    void throwsWhenReservationMissing() {
        when(reservationLoadPort.findByIdForUpdate(ReservationId.of(RESERVATION_ID))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.completeReservation(command()))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.RESERVATION_NOT_FOUND);

        verify(reservationSavePort, never()).save(any());
    }

    @Test
    @DisplayName("다른 가게의 예약이면 RESERVATION_NOT_FOUND로 막고 상태를 바꾸지 않으며 저장하지 않는다")
    void throwsNotFoundForOtherShopReservation() {
        Reservation reservation = reservation(99L, ReservationStatus.CONFIRMED);
        when(reservationLoadPort.findByIdForUpdate(ReservationId.of(RESERVATION_ID))).thenReturn(Optional.of(reservation));

        assertThatThrownBy(() -> service.completeReservation(command()))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.RESERVATION_NOT_FOUND);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        verify(reservationSavePort, never()).save(any());
    }

    @Test
    @DisplayName("PENDING 상태 예약은 RESERVATION_INVALID_STATUS로 거부하고 저장하지 않는다")
    void throwsInvalidStatus() {
        Reservation reservation = reservation(SHOP_ID, ReservationStatus.PENDING);
        when(reservationLoadPort.findByIdForUpdate(ReservationId.of(RESERVATION_ID))).thenReturn(Optional.of(reservation));

        assertThatThrownBy(() -> service.completeReservation(command()))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.RESERVATION_INVALID_STATUS);

        verify(reservationSavePort, never()).save(any());
    }

    private ReservationCompleteCommand command() {
        return ReservationCompleteCommand.of(CEO_ID, SHOP_ID, RESERVATION_ID);
    }

    private Reservation reservation(Long shopId, ReservationStatus status) {
        return Reservation.reconstitute(
            RESERVATION_ID, MemberId.of(1L), ShopId.of(shopId),
            LocalDate.of(2026, 8, 1), LocalTime.of(11, 0), 2, status, null, null
        );
    }
}
