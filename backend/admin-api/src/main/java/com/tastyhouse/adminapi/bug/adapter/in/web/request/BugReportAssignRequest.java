package com.tastyhouse.adminapi.bug.adapter.in.web.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import com.tastyhouse.application.bug.port.in.BugReportAssignCommand;

@Schema(description = "버그 제보 담당자 배정 요청")
public record BugReportAssignRequest(
    @NotNull(message = "담당 관리자 ID는 필수입니다.")
    @Positive(message = "담당 관리자 ID는 양수여야 합니다.")
    @Schema(description = "담당 관리자 ID", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    Long assigneeAdminId
) {

    public BugReportAssignCommand toCommand(Long bugReportId) {
        return new BugReportAssignCommand(bugReportId, assigneeAdminId());
    }
}
