package com.tastyhouse.application.rank.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.rank.model.RankPrize;
import com.tastyhouse.domain.rank.vo.RankPrizeId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface RankPrizeLoadPort {

    Optional<RankPrize> findActiveById(RankPrizeId id);

    default RankPrize loadActiveById(RankPrizeId id) {
        return findActiveById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.RANK_PRIZE_NOT_FOUND));
    }
}
