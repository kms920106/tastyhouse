package com.tastyhouse.application.notice.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.notice.model.Notice;
import com.tastyhouse.domain.notice.vo.NoticeId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface NoticeLoadPort {

    Optional<Notice> findActiveById(NoticeId noticeId);

    default Notice loadActiveById(NoticeId noticeId) {
        return findActiveById(noticeId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.NOTICE_NOT_FOUND));
    }
}
