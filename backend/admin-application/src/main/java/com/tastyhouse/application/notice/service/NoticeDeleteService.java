package com.tastyhouse.application.notice.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.notice.model.Notice;
import com.tastyhouse.domain.notice.vo.NoticeId;
import com.tastyhouse.application.notice.port.in.NoticeDeleteCommand;
import com.tastyhouse.application.notice.port.in.NoticeDeleteUseCase;
import com.tastyhouse.application.notice.port.out.write.NoticeLoadPort;
import com.tastyhouse.application.notice.port.out.write.NoticeSavePort;

@Service
@Transactional
class NoticeDeleteService implements NoticeDeleteUseCase {

    private final NoticeLoadPort noticeLoadPort;
    private final NoticeSavePort noticeSavePort;

    public NoticeDeleteService(NoticeLoadPort noticeLoadPort, NoticeSavePort noticeSavePort) {
        this.noticeLoadPort = noticeLoadPort;
        this.noticeSavePort = noticeSavePort;
    }

    @Override
    public void deleteNotice(NoticeDeleteCommand command) {
        NoticeId noticeId = NoticeId.of(command.noticeId());
        Notice notice = noticeLoadPort.loadActiveById(noticeId);

        notice.delete();
        noticeSavePort.save(notice);
    }
}
