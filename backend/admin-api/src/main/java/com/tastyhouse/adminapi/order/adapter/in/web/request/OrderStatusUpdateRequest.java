package com.tastyhouse.adminapi.order.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

import com.tastyhouse.application.order.port.in.OrderStatusChangeCommand;

@Schema(description = "주문 상태 변경 요청")
public record OrderStatusUpdateRequest(
    @NotBlank(message = "상태는 필수입니다.")
    @Schema(description = "변경할 주문 상태. CANCELLED는 결제 취소(PG 환불)와 쿠폰·포인트 반환을 함께 수행한다", example = "CONFIRMED", allowableValues = {"PENDING", "CONFIRMED", "PREPARING", "COMPLETED", "CANCELLED"}, requiredMode = Schema.RequiredMode.REQUIRED)
    String status
) {

    public OrderStatusChangeCommand toCommand(Long orderId) {
        return new OrderStatusChangeCommand(orderId, status());
    }
}
