package com.tastyhouse.adminapi.shop.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.shop.port.in.TagCreateCommand;

@Schema(description = "태그 등록 요청")
public record TagCreateRequest(
    @NotBlank(message = "태그명은 필수입니다.")
    @Size(max = 255, message = "태그명은 255자를 초과할 수 없습니다.")
    @Schema(description = "태그명", example = "혼밥", requiredMode = Schema.RequiredMode.REQUIRED)
    String tagName
) {

    public TagCreateCommand toCommand() {
        return new TagCreateCommand(tagName);
    }
}
