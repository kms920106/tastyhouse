package com.tastyhouse.adminapi.review.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;

@Schema(description = "리뷰 검색 요청")
public record ReviewSearchRequest(
    @Positive(message = "상점 ID는 양수여야 합니다.")
    @Schema(description = "상점 ID", example = "1")
    Long shopId,

    @Positive(message = "상품 ID는 양수여야 합니다.")
    @Schema(description = "상품 ID", example = "1")
    Long productId,

    @Positive(message = "작성 회원 ID는 양수여야 합니다.")
    @Schema(description = "작성 회원 ID", example = "1")
    Long memberId,

    @Schema(description = "숨김 여부 (null=전체, true=숨김만, false=노출만)", example = "false")
    Boolean hidden,

    @Schema(description = "사장님만보기 여부. 미지정 시 전체, true면 비공개 리뷰만, false면 공개 리뷰만 조회합니다.", example = "false")
    Boolean ownerOnly,

    @Schema(description = "내용 (부분 일치 검색)", example = "맛있어요")
    String content,

    @Schema(description = "최소 평점", example = "1.0")
    Double minRating,

    @Schema(description = "최대 평점", example = "5.0")
    Double maxRating
) {
}
