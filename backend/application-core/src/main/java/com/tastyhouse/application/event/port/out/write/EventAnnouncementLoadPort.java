package com.tastyhouse.application.event.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.event.model.EventAnnouncement;
import com.tastyhouse.domain.event.vo.EventId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface EventAnnouncementLoadPort {

    Optional<EventAnnouncement> findByEventId(EventId eventId);

    default EventAnnouncement loadByEventId(EventId eventId) {
        return findByEventId(eventId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.EVENT_ANNOUNCEMENT_NOT_FOUND));
    }

    boolean existsByEventId(EventId eventId);
}
