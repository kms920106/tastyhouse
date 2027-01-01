package com.tastyhouse.adminapi.faq.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.faq.port.in.FaqCategoryUpdateCommand;

@Schema(description = "FAQ 카테고리 수정 요청")
public record FaqCategoryUpdateRequest(
    @NotBlank(message = "카테고리 이름은 필수입니다.")
    @Size(max = 100, message = "카테고리 이름은 100자를 초과할 수 없습니다.")
    @Schema(description = "카테고리 이름", example = "결제", requiredMode = Schema.RequiredMode.REQUIRED)
    String name,

    @NotNull(message = "정렬 순서는 필수입니다.")
    @Schema(description = "정렬 순서", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    Integer sort,

    @NotNull(message = "노출 여부는 필수입니다.")
    @Schema(description = "노출 여부", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean visible
) {

    public FaqCategoryUpdateCommand toCommand(Long faqCategoryId) {
        return new FaqCategoryUpdateCommand(faqCategoryId, name, sort, visible);
    }
}
