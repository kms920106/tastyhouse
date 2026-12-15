package com.tastyhouse.webapi.reservation.adapter.in.web;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tastyhouse.application.auth.security.MemberUserDetails;
import com.tastyhouse.application.reservation.port.in.ReservationAvailabilityQueryUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationCancelCommand;
import com.tastyhouse.application.reservation.port.in.ReservationCancelUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationCompleteDetailQueryUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationCreateCommand;
import com.tastyhouse.application.reservation.port.in.ReservationCreateUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationDetailQueryUseCase;
import com.tastyhouse.application.reservation.port.in.ReservationMyListQueryUseCase;
import com.tastyhouse.apicommon.common.ApiResponse;
import com.tastyhouse.webapi.security.CurrentUser;
import com.tastyhouse.webapi.reservation.adapter.in.web.request.ReservationCreateRequest;
import com.tastyhouse.webapi.reservation.adapter.in.web.request.ReservationSearchRequest;
import com.tastyhouse.webapi.reservation.adapter.in.web.response.ReservationCompleteDetailResponse;
import com.tastyhouse.webapi.reservation.adapter.in.web.response.ReservationDetailResponse;
import com.tastyhouse.webapi.reservation.adapter.in.web.response.ReservationResponse;
import com.tastyhouse.webapi.reservation.adapter.in.web.response.ReservationSlotAvailabilityResponse;

@RestController
@RequestMapping("/api/reservations")
@Tag(name = "Reservation", description = "예약 API")
class ReservationApiController {

    private final ReservationAvailabilityQueryUseCase reservationAvailabilityQueryUseCase;
    private final ReservationCreateUseCase reservationCreateUseCase;
    private final ReservationMyListQueryUseCase reservationMyListQueryUseCase;
    private final ReservationCompleteDetailQueryUseCase reservationCompleteDetailQueryUseCase;
    private final ReservationDetailQueryUseCase reservationDetailQueryUseCase;
    private final ReservationCancelUseCase reservationCancelUseCase;

    public ReservationApiController(
        ReservationAvailabilityQueryUseCase reservationAvailabilityQueryUseCase,
        ReservationCreateUseCase reservationCreateUseCase,
        ReservationMyListQueryUseCase reservationMyListQueryUseCase,
        ReservationCompleteDetailQueryUseCase reservationCompleteDetailQueryUseCase,
        ReservationDetailQueryUseCase reservationDetailQueryUseCase,
        ReservationCancelUseCase reservationCancelUseCase
    ) {
        this.reservationAvailabilityQueryUseCase = reservationAvailabilityQueryUseCase;
        this.reservationCreateUseCase = reservationCreateUseCase;
        this.reservationMyListQueryUseCase = reservationMyListQueryUseCase;
        this.reservationCompleteDetailQueryUseCase = reservationCompleteDetailQueryUseCase;
        this.reservationDetailQueryUseCase = reservationDetailQueryUseCase;
        this.reservationCancelUseCase = reservationCancelUseCase;
    }

    @Operation(summary = "슬롯 가용성 조회", description = "가게의 특정 날짜 슬롯별 잔여/가용 정보를 조회합니다. 로그인 필수 — 내 예약 슬롯은 available=false로 반환.")
    @GetMapping("/v1/availability")
    public ResponseEntity<ApiResponse<ReservationSlotAvailabilityResponse>> getAvailability(
        @Valid @ModelAttribute ReservationSearchRequest search,
        @CurrentUser MemberUserDetails userDetails
    ) {
        ReservationSlotAvailabilityResponse response = ReservationSlotAvailabilityResponse.from(
            reservationAvailabilityQueryUseCase.getAvailability(search.shopId(), search.date(), userDetails.getMemberId())
        );
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(summary = "예약 생성", description = "가게 시간 슬롯에 예약을 신청합니다. (PENDING) 생성된 예약 ID를 반환합니다.")
    @PostMapping("/v1")
    public ResponseEntity<ApiResponse<Long>> create(
        @Valid @RequestBody ReservationCreateRequest request,
        @CurrentUser MemberUserDetails userDetails
    ) {
        ReservationCreateCommand command = request.toCommand(userDetails.getMemberId());
        Long reservationId = reservationCreateUseCase.createReservation(command);
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(ApiResponse.success(reservationId));
    }

    @Operation(summary = "내 예약 목록 조회", description = "로그인한 회원의 예약 목록을 조회합니다.")
    @GetMapping("/v1")
    public ResponseEntity<ApiResponse<List<ReservationResponse>>> getMyReservations(
        @CurrentUser MemberUserDetails userDetails
    ) {
        List<ReservationResponse> responses = reservationMyListQueryUseCase.getMyReservations(userDetails.getMemberId()).stream()
            .map(ReservationResponse::from)
            .toList();
        return ResponseEntity.ok(ApiResponse.success(responses));
    }

    @Operation(summary = "예약 완료 상세 조회", description = "본인의 예약 상세를 조회합니다.")
    @GetMapping("/v1/{id}/complete")
    public ResponseEntity<ApiResponse<ReservationCompleteDetailResponse>> getDetail(
        @PathVariable Long id,
        @CurrentUser MemberUserDetails userDetails
    ) {
        ReservationCompleteDetailResponse response = ReservationCompleteDetailResponse.from(
            reservationCompleteDetailQueryUseCase.getCompleteDetail(userDetails.getMemberId(), id)
        );
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(summary = "예약 상세 조회", description = "본인의 예약 단건 상세 정보를 조회합니다.")
    @GetMapping("/v1/{id}")
    public ResponseEntity<ApiResponse<ReservationDetailResponse>> getReservationDetail(
        @PathVariable Long id,
        @CurrentUser MemberUserDetails userDetails
    ) {
        ReservationDetailResponse response = ReservationDetailResponse.from(
            reservationDetailQueryUseCase.getReservationDetail(userDetails.getMemberId(), id)
        );
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @Operation(summary = "예약 취소", description = "본인의 예약을 취소합니다. (PENDING|CONFIRMED -> CANCELED)")
    @PatchMapping("/v1/{id}/cancel")
    public ResponseEntity<ApiResponse<Void>> cancel(
        @PathVariable Long id,
        @CurrentUser MemberUserDetails userDetails
    ) {
        ReservationCancelCommand command = ReservationCancelCommand.of(userDetails.getMemberId(), id);
        reservationCancelUseCase.cancelReservation(command);
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
