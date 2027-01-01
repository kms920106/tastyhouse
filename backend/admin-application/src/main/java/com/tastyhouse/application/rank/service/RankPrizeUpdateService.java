package com.tastyhouse.application.rank.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.rank.model.RankPrize;
import com.tastyhouse.domain.rank.vo.RankPrizeId;
import com.tastyhouse.application.rank.port.in.RankPrizeUpdateCommand;
import com.tastyhouse.application.rank.port.in.RankPrizeUpdateUseCase;
import com.tastyhouse.application.rank.port.out.write.RankPrizeLoadPort;
import com.tastyhouse.application.rank.port.out.write.RankPrizeSavePort;
import com.tastyhouse.application.shared.exception.AdminErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

@Service
@Transactional
class RankPrizeUpdateService implements RankPrizeUpdateUseCase {

    private final RankPrizeSavePort rankPrizeSavePort;
    private final RankPrizeLoadPort rankPrizeLoadPort;

    public RankPrizeUpdateService(
        RankPrizeSavePort rankPrizeSavePort,
        RankPrizeLoadPort rankPrizeLoadPort
    ) {
        this.rankPrizeSavePort = rankPrizeSavePort;
        this.rankPrizeLoadPort = rankPrizeLoadPort;
    }

    @Override
    public void updatePrize(RankPrizeUpdateCommand command) {
        Long imageFileId = command.imageFileId();
        RankPrizeId prizeId = RankPrizeId.of(command.rankPrizeId());
        RankPrize prize = rankPrizeLoadPort.findActiveById(prizeId)
            .orElseThrow(() -> new ResourceNotFoundException(AdminErrorCode.RANK_PRIZE_NOT_FOUND));
        UploadedFileId uploadedFileId = imageFileId == null ? null : UploadedFileId.of(imageFileId);

        prize.update(command.prizeRank(), command.name(), command.brand(), uploadedFileId);
        try {
            rankPrizeSavePort.saveImmediately(prize);
        } catch (UniqueConstraintConflictException e) {
            throw new ApplicationException(AdminErrorCode.RANK_PRIZE_RANK_DUPLICATED, e);
        }
    }
}
