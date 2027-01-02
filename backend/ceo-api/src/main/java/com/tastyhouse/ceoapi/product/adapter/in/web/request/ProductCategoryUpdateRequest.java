package com.tastyhouse.ceoapi.product.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.product.port.in.ProductCategoryUpdateCommand;

@Schema(description = "메뉴그룹명·설명 변경 요청")
public record ProductCategoryUpdateRequest(
    @NotNull(message = "가게 ID는 필수입니다.")
    @Positive(message = "가게 ID는 양수여야 합니다.")
    @Schema(description = "대상 가게 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    Long shopId,

    @NotBlank(message = "메뉴그룹명은 필수입니다.")
    @Size(max = 100, message = "메뉴그룹명은 100자 이하여야 합니다.")
    @Schema(description = "메뉴그룹명", example = "인기 메뉴", requiredMode = Schema.RequiredMode.REQUIRED)
    String name,

    @Size(max = 500, message = "메뉴그룹 설명은 500자 이하여야 합니다.")
    @Schema(description = "메뉴그룹 설명", example = "사장님이 가장 추천하는 메뉴들입니다.")
    String description
) {

    public ProductCategoryUpdateCommand toCommand(Long ceoId, Long productCategoryId) {
        return new ProductCategoryUpdateCommand(ceoId, productCategoryId, shopId, name, description);
    }
}
