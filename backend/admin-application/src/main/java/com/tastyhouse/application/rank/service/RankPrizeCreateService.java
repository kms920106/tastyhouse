package com.tastyhouse.application.rank.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.rank.model.RankPrize;
import com.tastyhouse.domain.rank.vo.RankPeriodId;
import com.tastyhouse.application.rank.port.in.RankPrizeCreateCommand;
import com.tastyhouse.application.rank.port.in.RankPrizeCreateUseCase;
import com.tastyhouse.application.rank.port.out.write.RankPrizeSavePort;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

@Service
@Transactional
class RankPrizeCreateService implements RankPrizeCreateUseCase {

    private final RankPrizeSavePort rankPrizeSavePort;

    public RankPrizeCreateService(RankPrizeSavePort rankPrizeSavePort) {
        this.rankPrizeSavePort = rankPrizeSavePort;
    }

    @Override
    public Long createPrize(RankPrizeCreateCommand command) {
        Long imageFileId = command.imageFileId();
        RankPeriodId rankPeriodId = RankPeriodId.of(command.rankPeriodId());
        UploadedFileId uploadedFileId = imageFileId == null ? null : UploadedFileId.of(imageFileId);

        RankPrize prize = RankPrize.of(rankPeriodId, command.prizeRank(), command.name(), command.brand(), uploadedFileId);
        try {
            return rankPrizeSavePort.saveImmediately(prize).getRankPrizeId().value();
        } catch (UniqueConstraintConflictException e) {
            throw new ApplicationException(AdminErrorCode.RANK_PRIZE_RANK_DUPLICATED, e);
        }
    }
}
