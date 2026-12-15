package com.tastyhouse.application.reservation.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.application.reservation.port.out.ReservationQueryPort;
import com.tastyhouse.application.reservation.port.out.ReservationResult;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shop.service.ShopOwnershipValidator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReservationShopListQueryServiceTest {

    private static final Long CEO_ID = 7L;
    private static final Long SHOP_ID = 10L;

    private ShopOwnershipValidator shopOwnershipValidator;
    private ReservationQueryPort reservationQueryPort;
    private ReservationShopListQueryService service;

    @BeforeEach
    void setUp() {
        shopOwnershipValidator = mock(ShopOwnershipValidator.class);
        reservationQueryPort = mock(ReservationQueryPort.class);
        service = new ReservationShopListQueryService(shopOwnershipValidator, reservationQueryPort);
    }

    @Test
    @DisplayName("소유한 가게면 그 가게의 예약 목록을 돌려준다")
    void returnsReservationsOfOwnedShop() {
        ReservationResult result = new ReservationResult(
            100L, SHOP_ID, "맛있는집", null, "서울시 중구 1", null, 1L, LocalDate.of(2026, 8, 1), LocalTime.of(11, 0), 2, "PENDING", null,
            LocalDateTime.of(2026, 7, 1, 10, 0)
        );
        when(reservationQueryPort.findReservationsByShopId(SHOP_ID)).thenReturn(List.of(result));

        List<ReservationResult> reservations = service.getShopReservations(CEO_ID, SHOP_ID);

        assertThat(reservations).containsExactly(result);
        verify(shopOwnershipValidator).validateOwnership(CEO_ID, SHOP_ID);
    }

    @Test
    @DisplayName("소유한 가게가 아니면 가게 접근 거부로 막고 예약 목록을 조회하지 않는다")
    void rejectsShopNotOwnedByCeo() {
        when(shopOwnershipValidator.validateOwnership(CEO_ID, SHOP_ID))
            .thenThrow(new ApplicationException(ApplicationErrorCode.SHOP_ACCESS_DENIED));

        assertThatThrownBy(() -> service.getShopReservations(CEO_ID, SHOP_ID))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.SHOP_ACCESS_DENIED);

        verifyNoInteractions(reservationQueryPort);
    }
}
