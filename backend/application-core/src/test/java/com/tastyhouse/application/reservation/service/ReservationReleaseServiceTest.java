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
import com.tastyhouse.domain.reservation.model.ReservationSlot;
import com.tastyhouse.domain.reservation.model.ReservationStatus;
import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.reservation.port.out.write.ReservationLoadPort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSavePort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSlotLoadPort;
import com.tastyhouse.application.reservation.port.out.write.ReservationSlotSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReservationReleaseServiceTest {

    private static final ReservationId RESERVATION_ID = ReservationId.of(100L);
    private static final MemberId MEMBER_ID = MemberId.of(1L);
    private static final ShopId SHOP_ID = ShopId.of(10L);
    private static final LocalDate DATE = LocalDate.of(2026, 8, 1);
    private static final LocalTime TIME = LocalTime.of(11, 0);

    private ReservationLoadPort reservationLoadPort;
    private ReservationSavePort reservationSavePort;
    private ReservationSlotLoadPort slotLoadPort;
    private ReservationSlotSavePort slotSavePort;
    private ReservationReleaseService service;

    @BeforeEach
    void setUp() {
        reservationLoadPort = mock(ReservationLoadPort.class);
        reservationSavePort = mock(ReservationSavePort.class);
        slotLoadPort = mock(ReservationSlotLoadPort.class);
        slotSavePort = mock(ReservationSlotSavePort.class);
        service = new ReservationReleaseService(reservationLoadPort, reservationSavePort, slotLoadPort, slotSavePort);
    }

    @Test
    @DisplayName("회원 본인의 예약을 취소하면 저장하고 슬롯 자리 1건을 반납한다")
    void cancelByMember_cancelsAndReleasesSlot() {
        Reservation reservation = pendingReservation();
        ReservationSlot slot = slotWithReservedCount(2);
        when(reservationLoadPort.findByIdForUpdate(RESERVATION_ID)).thenReturn(Optional.of(reservation));
        when(slotLoadPort.findByShopAndDateAndTime(SHOP_ID, DATE, TIME)).thenReturn(Optional.of(slot));

        service.cancelByMember(RESERVATION_ID, MEMBER_ID);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(slot.getReservedCount()).isEqualTo(1);
        verify(reservationLoadPort).findByIdForUpdate(RESERVATION_ID);
        verify(reservationSavePort).save(reservation);
        verify(slotSavePort).save(slot);
    }

    @Test
    @DisplayName("다른 회원의 예약을 취소하면 RESERVATION_ACCESS_DENIED로 막고 슬롯을 반납하지 않는다")
    void cancelByMember_otherMember_throws() {
        when(reservationLoadPort.findByIdForUpdate(RESERVATION_ID)).thenReturn(Optional.of(pendingReservation()));

        assertThatThrownBy(() -> service.cancelByMember(RESERVATION_ID, MemberId.of(99L)))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.RESERVATION_ACCESS_DENIED);

        verify(reservationSavePort, never()).save(any());
        verifyNoInteractions(slotLoadPort, slotSavePort);
    }

    @Test
    @DisplayName("가게 소속 예약을 거절하면 저장하고 슬롯 자리 1건을 반납한다")
    void rejectByShop_rejectsAndReleasesSlot() {
        Reservation reservation = pendingReservation();
        ReservationSlot slot = slotWithReservedCount(3);
        when(reservationLoadPort.findByIdForUpdate(RESERVATION_ID)).thenReturn(Optional.of(reservation));
        when(slotLoadPort.findByShopAndDateAndTime(SHOP_ID, DATE, TIME)).thenReturn(Optional.of(slot));

        service.rejectByShop(RESERVATION_ID, SHOP_ID);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REJECTED);
        assertThat(slot.getReservedCount()).isEqualTo(2);
        verify(reservationLoadPort).findByIdForUpdate(RESERVATION_ID);
        verify(reservationSavePort).save(reservation);
        verify(slotSavePort).save(slot);
    }

    @Test
    @DisplayName("다른 가게의 예약을 거절하면 RESERVATION_NOT_FOUND로 막고 슬롯을 반납하지 않는다")
    void rejectByShop_otherShop_throwsNotFound() {
        Reservation reservation = pendingReservation();
        when(reservationLoadPort.findByIdForUpdate(RESERVATION_ID)).thenReturn(Optional.of(reservation));

        assertThatThrownBy(() -> service.rejectByShop(RESERVATION_ID, ShopId.of(99L)))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.RESERVATION_NOT_FOUND);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.PENDING);
        verify(reservationSavePort, never()).save(any());
        verifyNoInteractions(slotLoadPort, slotSavePort);
    }

    @Test
    @DisplayName("예약이 없으면 RESERVATION_NOT_FOUND를 던진다")
    void rejectByShop_missingReservation_throwsNotFound() {
        when(reservationLoadPort.findByIdForUpdate(RESERVATION_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.rejectByShop(RESERVATION_ID, SHOP_ID))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.RESERVATION_NOT_FOUND);

        verify(reservationSavePort, never()).save(any());
    }

    @Test
    @DisplayName("슬롯 행이 없으면 반납을 생략하고 예외 없이 거절한다")
    void rejectByShop_withoutSlot_skipsRelease() {
        Reservation reservation = pendingReservation();
        when(reservationLoadPort.findByIdForUpdate(RESERVATION_ID)).thenReturn(Optional.of(reservation));
        when(slotLoadPort.findByShopAndDateAndTime(SHOP_ID, DATE, TIME)).thenReturn(Optional.empty());

        service.rejectByShop(RESERVATION_ID, SHOP_ID);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.REJECTED);
        verify(reservationSavePort).save(reservation);
        verifyNoInteractions(slotSavePort);
    }

    private Reservation pendingReservation() {
        return Reservation.reconstitute(
            RESERVATION_ID.value(), MEMBER_ID, SHOP_ID, DATE, TIME, 2, ReservationStatus.PENDING, null, null
        );
    }

    private ReservationSlot slotWithReservedCount(int reservedCount) {
        return ReservationSlot.reconstitute(1L, SHOP_ID, DATE, TIME, 5, reservedCount, 0L);
    }
}
