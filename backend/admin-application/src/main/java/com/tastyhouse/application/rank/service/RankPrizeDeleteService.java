package com.tastyhouse.application.rank.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.rank.model.RankPrize;
import com.tastyhouse.domain.rank.vo.RankPrizeId;
import com.tastyhouse.application.rank.port.in.RankPrizeDeleteCommand;
import com.tastyhouse.application.rank.port.in.RankPrizeDeleteUseCase;
import com.tastyhouse.application.rank.port.out.write.RankPrizeLoadPort;
import com.tastyhouse.application.rank.port.out.write.RankPrizeSavePort;

@Service
@Transactional
class RankPrizeDeleteService implements RankPrizeDeleteUseCase {

    private final RankPrizeSavePort rankPrizeSavePort;
    private final RankPrizeLoadPort rankPrizeLoadPort;

    public RankPrizeDeleteService(
        RankPrizeSavePort rankPrizeSavePort,
        RankPrizeLoadPort rankPrizeLoadPort
    ) {
        this.rankPrizeSavePort = rankPrizeSavePort;
        this.rankPrizeLoadPort = rankPrizeLoadPort;
    }

    @Override
    public void deletePrize(RankPrizeDeleteCommand command) {
        RankPrizeId prizeId = RankPrizeId.of(command.rankPrizeId());
        RankPrize prize = rankPrizeLoadPort.loadActiveById(prizeId);

        rankPrizeSavePort.delete(prize);
    }
}
