package com.tastyhouse.adminapi.policy.adapter.in.web.request;

import java.time.LocalDateTime;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.tastyhouse.application.policy.port.in.PolicyUpdateCommand;

@Schema(description = "약관 수정 요청")
public record PolicyUpdateRequest(
    @NotBlank(message = "제목은 필수입니다.")
    @Size(max = 200, message = "제목은 200자를 초과할 수 없습니다.")
    @Schema(description = "제목", example = "이용약관 (개정)", requiredMode = Schema.RequiredMode.REQUIRED)
    String title,

    @NotBlank(message = "내용은 필수입니다.")
    @Schema(description = "약관 본문 내용", example = "제1조 (목적) ...", requiredMode = Schema.RequiredMode.REQUIRED)
    String content,

    @NotNull(message = "필수 동의 여부는 필수입니다.")
    @Schema(description = "필수 동의 여부", example = "true", requiredMode = Schema.RequiredMode.REQUIRED)
    boolean mandatory,

    @NotNull(message = "시행일은 필수입니다.")
    @Schema(description = "시행일", example = "2026-06-01T00:00:00", requiredMode = Schema.RequiredMode.REQUIRED)
    LocalDateTime effectiveDate,

    @Size(max = 100, message = "수정자는 100자를 초과할 수 없습니다.")
    @Schema(description = "수정자", example = "admin")
    String updatedBy
) {

    public PolicyUpdateCommand toCommand(Long policyDocumentId) {
        return new PolicyUpdateCommand(policyDocumentId, title, content, mandatory, effectiveDate, updatedBy);
    }
}
