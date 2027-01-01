package com.tastyhouse.application.rank.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.rank.model.RankPeriod;
import com.tastyhouse.domain.rank.vo.RankPeriodId;
import com.tastyhouse.application.rank.port.in.RankPeriodUpdateCommand;
import com.tastyhouse.application.rank.port.in.RankPeriodUpdateUseCase;
import com.tastyhouse.application.rank.port.out.write.RankPeriodLoadPort;
import com.tastyhouse.application.rank.port.out.write.RankPeriodSavePort;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

@Service
@Transactional
class RankPeriodUpdateService implements RankPeriodUpdateUseCase {

    private final RankPeriodSavePort rankPeriodSavePort;
    private final RankPeriodLoadPort rankPeriodLoadPort;

    public RankPeriodUpdateService(
        RankPeriodSavePort rankPeriodSavePort,
        RankPeriodLoadPort rankPeriodLoadPort
    ) {
        this.rankPeriodSavePort = rankPeriodSavePort;
        this.rankPeriodLoadPort = rankPeriodLoadPort;
    }

    @Override
    public void updatePeriod(RankPeriodUpdateCommand command) {
        RankPeriodId periodId = RankPeriodId.of(command.rankPeriodId());
        RankPeriod period = rankPeriodLoadPort.findActiveById(periodId)
            .orElseThrow(() -> new ResourceNotFoundException(AdminErrorCode.RANK_PERIOD_NOT_FOUND));

        period.update(command.startAt(), command.endAt(), command.visible());
        rankPeriodSavePort.save(period);
    }
}
