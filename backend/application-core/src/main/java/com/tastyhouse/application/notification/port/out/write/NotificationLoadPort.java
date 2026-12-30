package com.tastyhouse.application.notification.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.notification.model.Notification;
import com.tastyhouse.domain.notification.vo.NotificationId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface NotificationLoadPort {

    Optional<Notification> findById(NotificationId notificationId);

    default Notification loadById(NotificationId notificationId) {
        return findById(notificationId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.NOTIFICATION_NOT_FOUND));
    }

    List<Notification> findUnreadByMemberId(MemberId memberId);
}
