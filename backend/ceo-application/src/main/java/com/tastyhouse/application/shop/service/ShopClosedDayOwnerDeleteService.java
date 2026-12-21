package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.application.shop.port.in.ShopClosedDayOwnerDeleteCommand;
import com.tastyhouse.application.shop.port.in.ShopClosedDayOwnerDeleteUseCase;

@Service
@Transactional
class ShopClosedDayOwnerDeleteService implements ShopClosedDayOwnerDeleteUseCase {

    private final ShopBusinessHourService shopBusinessHourService;
    private final ShopBusinessHourOwnerValidator shopBusinessHourOwnerValidator;

    public ShopClosedDayOwnerDeleteService(
        ShopBusinessHourService shopBusinessHourService,
        ShopBusinessHourOwnerValidator shopBusinessHourOwnerValidator
    ) {
        this.shopBusinessHourService = shopBusinessHourService;
        this.shopBusinessHourOwnerValidator = shopBusinessHourOwnerValidator;
    }

    @Override
    public void deleteClosedDay(ShopClosedDayOwnerDeleteCommand command) {
        Long ceoId = command.ceoId();
        Long closedDayId = command.closedDayId();

        shopBusinessHourOwnerValidator.validateClosedDayOwnership(ceoId, closedDayId);
        ShopChangeActor actor = ShopChangeActor.ceo(ceoId);
        shopBusinessHourService.deleteClosedDay(closedDayId, actor);
    }
}
