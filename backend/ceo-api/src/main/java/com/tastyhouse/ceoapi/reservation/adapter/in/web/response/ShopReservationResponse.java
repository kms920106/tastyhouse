package com.tastyhouse.ceoapi.reservation.adapter.in.web.response;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import io.swagger.v3.oas.annotations.media.Schema;

import com.tastyhouse.application.reservation.port.out.ReservationResult;

@Schema(description = "점주 가게 예약 응답")
public record ShopReservationResponse(
    @Schema(description = "예약 ID", example = "1")
    Long id,

    @Schema(description = "가게 ID", example = "1")
    Long shopId,

    @Schema(description = "가게명", example = "맛있는집")
    String shopName,

    @Schema(description = "예약자 회원 ID", example = "2")
    Long memberId,

    @Schema(description = "예약 날짜", example = "2026-06-10")
    LocalDate reservationDate,

    @Schema(description = "예약 시간", example = "13:00")
    LocalTime reservationTime,

    @Schema(description = "방문 인원", example = "4")
    Integer partySize,

    @Schema(description = "예약 상태 (PENDING·CONFIRMED·REJECTED·CANCELED·COMPLETED)", example = "PENDING")
    String status,

    @Schema(description = "요청사항", example = "창가 자리 부탁드립니다")
    String request,

    @Schema(description = "예약 생성 일시", example = "2026-06-01T10:00:00")
    LocalDateTime createdAt
) {

    public static ShopReservationResponse from(ReservationResult result) {
        return new ShopReservationResponse(
            result.id(),
            result.shopId(),
            result.shopName(),
            result.memberId(),
            result.reservationDate(),
            result.reservationTime(),
            result.partySize(),
            result.status(),
            result.request(),
            result.createdAt()
        );
    }
}
