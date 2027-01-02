package com.tastyhouse.webapi.faq.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;

@Schema(description = "FAQ 목록 조회 요청")
public record FaqSearchRequest(
    @Positive(message = "FAQ 카테고리 ID는 양수여야 합니다.")
    @Schema(description = "FAQ 카테고리 ID (미입력 시 전체 조회)", example = "1")
    Long categoryId
) {
}
