package com.tastyhouse.ceoapi.product.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Schema(description = "옵션그룹 목록 조회 조건")
public record ProductOptionGroupSearchRequest(
    @NotNull(message = "가게 ID는 필수입니다.")
    @Positive(message = "가게 ID는 양수여야 합니다.")
    @Schema(description = "대상 가게 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    Long shopId
) {
}
