package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.shop.model.ShopChangeActionType;
import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopChangeType;
import com.tastyhouse.domain.shop.model.ShopChangeValueFormatter;
import com.tastyhouse.domain.shop.model.ShopTemporaryClosure;
import com.tastyhouse.application.shared.exception.CeoErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.in.ShopTemporaryClosureDeleteCommand;
import com.tastyhouse.application.shop.port.in.ShopTemporaryClosureDeleteUseCase;
import com.tastyhouse.application.shop.port.out.write.ShopTemporaryClosureLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopTemporaryClosureSavePort;

@Service
@Transactional
class ShopTemporaryClosureDeleteService implements ShopTemporaryClosureDeleteUseCase {

    private final ShopTemporaryClosureLoadPort shopTemporaryClosureLoadPort;
    private final ShopTemporaryClosureSavePort shopTemporaryClosureSavePort;
    private final ShopChangeHistoryRecorder shopChangeHistoryRecorder;
    private final ShopOwnershipValidator shopOwnershipValidator;

    public ShopTemporaryClosureDeleteService(
        ShopTemporaryClosureLoadPort shopTemporaryClosureLoadPort,
        ShopTemporaryClosureSavePort shopTemporaryClosureSavePort,
        ShopChangeHistoryRecorder shopChangeHistoryRecorder,
        ShopOwnershipValidator shopOwnershipValidator
    ) {
        this.shopTemporaryClosureLoadPort = shopTemporaryClosureLoadPort;
        this.shopTemporaryClosureSavePort = shopTemporaryClosureSavePort;
        this.shopChangeHistoryRecorder = shopChangeHistoryRecorder;
        this.shopOwnershipValidator = shopOwnershipValidator;
    }

    @Override
    public void deleteTemporaryClosure(ShopTemporaryClosureDeleteCommand command) {
        Long ceoId = command.ceoId();
        Long temporaryClosureId = command.temporaryClosureId();

        ShopTemporaryClosure temporaryClosure = shopTemporaryClosureLoadPort.findById(temporaryClosureId)
            .orElseThrow(() -> new ResourceNotFoundException(CeoErrorCode.SHOP_TEMPORARY_CLOSURE_NOT_FOUND));
        shopOwnershipValidator.validateOwnership(ceoId, temporaryClosure.getShopId().value());
        shopTemporaryClosureSavePort.deleteById(temporaryClosureId);

        ShopChangeActor actor = ShopChangeActor.ceo(ceoId);
        shopChangeHistoryRecorder.record(
            temporaryClosure.getShopId(),
            ShopChangeType.TEMPORARY_CLOSURE,
            ShopChangeActionType.DELETE,
            actor,
            describeTemporaryClosure(temporaryClosure),
            null
        );
    }

    private String describeTemporaryClosure(ShopTemporaryClosure temporaryClosure) {
        return ShopChangeValueFormatter.dateRange(temporaryClosure.getStartDate(), temporaryClosure.getEndDate());
    }
}
