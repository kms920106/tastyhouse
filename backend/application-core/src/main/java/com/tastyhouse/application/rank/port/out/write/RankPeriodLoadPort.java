package com.tastyhouse.application.rank.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.rank.model.RankPeriod;
import com.tastyhouse.domain.rank.vo.RankPeriodId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface RankPeriodLoadPort {

    Optional<RankPeriod> findActiveById(RankPeriodId id);

    default RankPeriod loadActiveById(RankPeriodId id) {
        return findActiveById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.RANK_PERIOD_NOT_FOUND));
    }
}
