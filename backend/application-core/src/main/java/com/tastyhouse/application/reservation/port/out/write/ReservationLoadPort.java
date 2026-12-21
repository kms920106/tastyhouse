package com.tastyhouse.application.reservation.port.out.write;

import java.time.LocalDate;
import java.util.Optional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.reservation.model.Reservation;
import com.tastyhouse.domain.reservation.vo.ReservationId;
import com.tastyhouse.domain.shop.vo.ShopId;

public interface ReservationLoadPort {

    Optional<Reservation> findByIdForUpdate(ReservationId id);

    boolean existsBlockingByMemberShopDate(MemberId memberId, ShopId shopId, LocalDate date);
}
