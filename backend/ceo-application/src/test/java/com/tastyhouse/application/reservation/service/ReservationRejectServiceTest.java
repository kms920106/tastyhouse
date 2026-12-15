package com.tastyhouse.application.reservation.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.reservation.port.in.ReservationRejectCommand;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shop.service.ShopOwnershipValidator;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReservationRejectServiceTest {

    private static final Long CEO_ID = 7L;
    private static final Long SHOP_ID = 10L;
    private static final Long RESERVATION_ID = 100L;

    private ShopOwnershipValidator shopOwnershipValidator;
    private ReservationReleaseService reservationReleaseService;
    private ReservationRejectService service;

    @BeforeEach
    void setUp() {
        shopOwnershipValidator = mock(ShopOwnershipValidator.class);
        reservationReleaseService = mock(ReservationReleaseService.class);
        service = new ReservationRejectService(shopOwnershipValidator, reservationReleaseService);
    }

    @Test
    @DisplayName("소유한 가게면 경로의 가게 기준으로 거절과 슬롯 반납을 위임한다")
    void delegatesRejectByShopForOwnedShop() {
        service.rejectReservation(ReservationRejectCommand.of(CEO_ID, SHOP_ID, RESERVATION_ID));

        verify(shopOwnershipValidator).validateOwnership(CEO_ID, SHOP_ID);
        verify(reservationReleaseService).rejectByShop(ReservationId.of(RESERVATION_ID), ShopId.of(SHOP_ID));
    }

    @Test
    @DisplayName("소유한 가게가 아니면 가게 접근 거부로 막고 거절을 위임하지 않는다")
    void rejectsShopNotOwnedByCeo() {
        when(shopOwnershipValidator.validateOwnership(CEO_ID, SHOP_ID))
            .thenThrow(new ApplicationException(ApplicationErrorCode.SHOP_ACCESS_DENIED));

        assertThatThrownBy(() -> service.rejectReservation(ReservationRejectCommand.of(CEO_ID, SHOP_ID, RESERVATION_ID)))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.SHOP_ACCESS_DENIED);

        verifyNoInteractions(reservationReleaseService);
    }
}
