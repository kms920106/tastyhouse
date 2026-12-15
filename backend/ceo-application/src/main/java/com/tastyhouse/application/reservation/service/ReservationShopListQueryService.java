package com.tastyhouse.application.reservation.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.application.reservation.port.in.ReservationShopListQueryUseCase;
import com.tastyhouse.application.reservation.port.out.ReservationQueryPort;
import com.tastyhouse.application.reservation.port.out.ReservationResult;
import com.tastyhouse.application.shop.service.ShopOwnershipValidator;

@Service
@Transactional(readOnly = true)
class ReservationShopListQueryService implements ReservationShopListQueryUseCase {

    private final ShopOwnershipValidator shopOwnershipValidator;
    private final ReservationQueryPort reservationQueryPort;

    public ReservationShopListQueryService(
        ShopOwnershipValidator shopOwnershipValidator,
        ReservationQueryPort reservationQueryPort
    ) {
        this.shopOwnershipValidator = shopOwnershipValidator;
        this.reservationQueryPort = reservationQueryPort;
    }

    @Override
    public List<ReservationResult> getShopReservations(Long ceoId, Long shopId) {
        shopOwnershipValidator.validateOwnership(ceoId, shopId);

        return reservationQueryPort.findReservationsByShopId(shopId);
    }
}
