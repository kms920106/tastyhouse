package com.tastyhouse.infrastructure.jpa.reservation.persistence;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.reservation.model.Reservation;
import com.tastyhouse.domain.reservation.model.ReservationStatus;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ReservationPersistenceAdapterTest {

    private static final LocalDate RESERVATION_DATE = LocalDate.of(2026, 10, 10);
    private static final LocalTime RESERVATION_TIME = LocalTime.of(13, 0);

    private final ReservationJpaRepository reservationJpaRepository = mock(ReservationJpaRepository.class);

    private final ReservationPersistenceAdapter adapter = new ReservationPersistenceAdapter(null, reservationJpaRepository);

    @Test
    @DisplayName("새 예약 insert의 유니크 제약 위반은 포트 예외 UniqueConstraintConflictException으로 번역되고 원인 예외가 보존된다")
    void translatesUniqueViolationOnInsert() {
        DataIntegrityViolationException cause =
            new DataIntegrityViolationException("uk_reservation_member_shop_date_blocking");
        when(reservationJpaRepository.save(any())).thenThrow(cause);

        Reservation newReservation = Reservation.of(
            MemberId.of(1L), ShopId.of(2L), RESERVATION_DATE, RESERVATION_TIME, 2, null);

        assertThatThrownBy(() -> adapter.save(newReservation))
            .isInstanceOf(UniqueConstraintConflictException.class)
            .hasCause(cause);
    }

    @Test
    @DisplayName("기존 예약 저장은 insert 없이 조회한 엔티티에 상태 변경만 적용하고 예외를 번역하지 않는다")
    void appliesChangesToLoadedEntityOnUpdate() {
        ReservationJpaEntity entity = ReservationJpaEntity.create(
            1L, 2L, RESERVATION_DATE, RESERVATION_TIME, 2, ReservationStatus.PENDING.name(), null);
        when(reservationJpaRepository.findById(10L)).thenReturn(Optional.of(entity));
        Reservation canceled = Reservation.reconstitute(
            10L, MemberId.of(1L), ShopId.of(2L), RESERVATION_DATE, RESERVATION_TIME, 2,
            ReservationStatus.CANCELED, null, LocalDateTime.of(2026, 10, 1, 9, 0));

        Reservation saved = adapter.save(canceled);

        assertThat(entity.getStatus()).isEqualTo(ReservationStatus.CANCELED.name());
        assertThat(saved.getStatus()).isEqualTo(ReservationStatus.CANCELED);
        verify(reservationJpaRepository, never()).save(any());
    }

    @Test
    @DisplayName("기존 예약이 없으면 번역 없이 IllegalStateException이 그대로 전파된다")
    void missingReservationOnUpdateIsNotTranslated() {
        when(reservationJpaRepository.findById(10L)).thenReturn(Optional.empty());
        Reservation canceled = Reservation.reconstitute(
            10L, MemberId.of(1L), ShopId.of(2L), RESERVATION_DATE, RESERVATION_TIME, 2,
            ReservationStatus.CANCELED, null, LocalDateTime.of(2026, 10, 1, 9, 0));

        assertThatThrownBy(() -> adapter.save(canceled))
            .isInstanceOf(IllegalStateException.class);
    }
}
