package com.tastyhouse.adminapi.product.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;

@Schema(description = "상품 검색 요청")
public record ProductSearchRequest(
    @Positive(message = "매장 ID는 양수여야 합니다.")
    @Schema(description = "매장 ID", example = "1")
    Long shopId,

    @Positive(message = "카테고리 ID는 양수여야 합니다.")
    @Schema(description = "카테고리 ID", example = "1")
    Long productCategoryId,

    @Schema(description = "상품명 (부분 일치 검색)", example = "불닭")
    String name,

    @Schema(description = "노출 여부", example = "true")
    Boolean visible,

    @Schema(description = "품절 여부", example = "false")
    Boolean soldOut
) {
}
