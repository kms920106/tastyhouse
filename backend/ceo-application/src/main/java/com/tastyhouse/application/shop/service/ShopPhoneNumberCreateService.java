package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberCreateCommand;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberCreateUseCase;

@Service
@Transactional
class ShopPhoneNumberCreateService implements ShopPhoneNumberCreateUseCase {

    private final ShopPhoneNumberService shopPhoneNumberService;
    private final ShopOwnershipValidator shopOwnershipValidator;

    public ShopPhoneNumberCreateService(ShopPhoneNumberService shopPhoneNumberService, ShopOwnershipValidator shopOwnershipValidator) {
        this.shopPhoneNumberService = shopPhoneNumberService;
        this.shopOwnershipValidator = shopOwnershipValidator;
    }

    @Override
    public Long addPhoneNumber(ShopPhoneNumberCreateCommand command) {
        Long ceoId = command.ceoId();
        Long shopId = command.shopId();
        String phoneNumber = command.phoneNumber();
        boolean virtual = command.virtual();

        shopOwnershipValidator.validateOwnershipForUpdate(ceoId, shopId);
        ShopChangeActor actor = ShopChangeActor.ceo(ceoId);
        return shopPhoneNumberService.addPhoneNumber(ShopId.of(shopId), phoneNumber, virtual, actor);
    }
}
