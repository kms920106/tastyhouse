package com.tastyhouse.application.bug.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.bug.model.BugReport;
import com.tastyhouse.domain.bug.vo.BugReportId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface BugReportLoadPort {

    Optional<BugReport> findByIdForUpdate(BugReportId bugReportId);

    default BugReport loadByIdForUpdate(BugReportId bugReportId) {
        return findByIdForUpdate(bugReportId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.BUG_REPORT_NOT_FOUND));
    }
}
