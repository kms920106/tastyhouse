package com.tastyhouse.ceoapi.reservation.adapter.in.web;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tastyhouse.application.auth.security.CeoUserDetails;
import com.tastyhouse.application.reservation.port.in.ReservationCompleteCommand;
import com.tastyhouse.application.reservation.port.in.ReservationCompleteUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationConfirmCommand;
import com.tastyhouse.application.reservation.port.in.ReservationConfirmUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationDetailByIdQueryUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationRejectCommand;
import com.tastyhouse.application.reservation.port.in.ReservationRejectUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationShopListQueryUseCase;
import com.tastyhouse.apicommon.common.ApiResponse;
import com.tastyhouse.ceoapi.reservation.adapter.in.web.response.ShopReservationResponse;

@Tag(name = "Ceo Shop Reservation", description = "점주 예약 관리 API")
@RestController
@RequestMapping("/api/shops")
class ShopReservationApiController {

    private final ReservationShopListQueryUseCase reservationShopListQueryUseCase;
    private final ReservationConfirmUseCase reservationConfirmUseCase;
    private final ReservationRejectUseCase reservationRejectUseCase;
    private final ReservationCompleteUseCase reservationCompleteUseCase;
    private final ReservationDetailByIdQueryUseCase reservationDetailByIdQueryUseCase;

    public ShopReservationApiController(
        ReservationShopListQueryUseCase reservationShopListQueryUseCase,
        ReservationConfirmUseCase reservationConfirmUseCase,
        ReservationRejectUseCase reservationRejectUseCase,
        ReservationCompleteUseCase reservationCompleteUseCase,
        ReservationDetailByIdQueryUseCase reservationDetailByIdQueryUseCase
    ) {
        this.reservationShopListQueryUseCase = reservationShopListQueryUseCase;
        this.reservationConfirmUseCase = reservationConfirmUseCase;
        this.reservationRejectUseCase = reservationRejectUseCase;
        this.reservationCompleteUseCase = reservationCompleteUseCase;
        this.reservationDetailByIdQueryUseCase = reservationDetailByIdQueryUseCase;
    }

    @Operation(summary = "가게 예약 목록 조회", description = "로그인한 점주가 소유한 가게의 예약 목록을 조회합니다.")
    @GetMapping("/v1/{id}/reservations")
    public ResponseEntity<ApiResponse<List<ShopReservationResponse>>> getShopReservations(
        @AuthenticationPrincipal CeoUserDetails userDetails,
        @PathVariable Long id
    ) {
        List<ShopReservationResponse> responses = reservationShopListQueryUseCase.getShopReservations(userDetails.getCeoId(), id).stream()
            .map(ShopReservationResponse::from)
            .toList();
        return ResponseEntity.ok(ApiResponse.success(responses));
    }

    @Operation(summary = "예약 승인", description = "로그인한 점주가 소유한 가게의 예약을 승인합니다. (PENDING -> CONFIRMED) 다른 가게의 예약이면 예약을 찾을 수 없다고 응답합니다.")
    @PatchMapping("/v1/{id}/reservations/{reservationId}/confirm")
    public ResponseEntity<ApiResponse<ShopReservationResponse>> confirm(
        @AuthenticationPrincipal CeoUserDetails userDetails,
        @PathVariable Long id,
        @PathVariable Long reservationId
    ) {
        ReservationConfirmCommand command = ReservationConfirmCommand.of(userDetails.getCeoId(), id, reservationId);
        reservationConfirmUseCase.confirmReservation(command);
        ShopReservationResponse response = ShopReservationResponse.from(reservationDetailByIdQueryUseCase.getReservation(reservationId));
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(summary = "예약 거절", description = "로그인한 점주가 소유한 가게의 예약을 거절합니다. (PENDING -> REJECTED, 정원 반납) 다른 가게의 예약이면 예약을 찾을 수 없다고 응답합니다.")
    @PatchMapping("/v1/{id}/reservations/{reservationId}/reject")
    public ResponseEntity<ApiResponse<ShopReservationResponse>> reject(
        @AuthenticationPrincipal CeoUserDetails userDetails,
        @PathVariable Long id,
        @PathVariable Long reservationId
    ) {
        ReservationRejectCommand command = ReservationRejectCommand.of(userDetails.getCeoId(), id, reservationId);
        reservationRejectUseCase.rejectReservation(command);
        ShopReservationResponse response = ShopReservationResponse.from(reservationDetailByIdQueryUseCase.getReservation(reservationId));
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(summary = "방문 완료", description = "로그인한 점주가 소유한 가게의 예약을 방문 완료 처리합니다. (CONFIRMED -> COMPLETED) 다른 가게의 예약이면 예약을 찾을 수 없다고 응답합니다.")
    @PatchMapping("/v1/{id}/reservations/{reservationId}/complete")
    public ResponseEntity<ApiResponse<ShopReservationResponse>> complete(
        @AuthenticationPrincipal CeoUserDetails userDetails,
        @PathVariable Long id,
        @PathVariable Long reservationId
    ) {
        ReservationCompleteCommand command = ReservationCompleteCommand.of(userDetails.getCeoId(), id, reservationId);
        reservationCompleteUseCase.completeReservation(command);
        ShopReservationResponse response = ShopReservationResponse.from(reservationDetailByIdQueryUseCase.getReservation(reservationId));
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
