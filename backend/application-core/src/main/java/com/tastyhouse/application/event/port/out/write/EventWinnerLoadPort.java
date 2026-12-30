package com.tastyhouse.application.event.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.event.model.EventWinner;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface EventWinnerLoadPort {

    Optional<EventWinner> findActiveById(Long id);

    default EventWinner loadActiveById(Long id) {
        return findActiveById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.EVENT_WINNER_NOT_FOUND));
    }
}
