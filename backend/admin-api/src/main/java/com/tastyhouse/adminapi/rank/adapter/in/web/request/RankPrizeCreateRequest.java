package com.tastyhouse.adminapi.rank.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.rank.port.in.RankPrizeCreateCommand;

@Schema(description = "랭킹 경품 등록 요청")
public record RankPrizeCreateRequest(
    @NotNull(message = "등수는 필수입니다.")
    @Schema(description = "등수", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    Integer prizeRank,

    @NotBlank(message = "경품명은 필수입니다.")
    @Size(max = 200, message = "경품명은 200자를 초과할 수 없습니다.")
    @Schema(description = "경품명", example = "아이패드 Pro 11인치", requiredMode = Schema.RequiredMode.REQUIRED)
    String name,

    @NotBlank(message = "브랜드는 필수입니다.")
    @Size(max = 100, message = "브랜드는 100자를 초과할 수 없습니다.")
    @Schema(description = "브랜드", example = "Apple", requiredMode = Schema.RequiredMode.REQUIRED)
    String brand,

    @Positive(message = "이미지 파일 ID는 양수여야 합니다.")
    @Schema(description = "업로드된 이미지 파일 ID", example = "55")
    Long imageFileId
) {

    public RankPrizeCreateCommand toCommand(Long rankPeriodId) {
        return new RankPrizeCreateCommand(rankPeriodId, prizeRank(), name(), brand(), imageFileId());
    }
}
