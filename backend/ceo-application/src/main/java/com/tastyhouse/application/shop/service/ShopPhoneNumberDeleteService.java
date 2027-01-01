package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberDeleteCommand;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberDeleteUseCase;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberLoadPort;

@Service
@Transactional
class ShopPhoneNumberDeleteService implements ShopPhoneNumberDeleteUseCase {

    private final ShopPhoneNumberService shopPhoneNumberService;
    private final ShopPhoneNumberLoadPort shopPhoneNumberLoadPort;
    private final ShopOwnershipValidator shopOwnershipValidator;

    public ShopPhoneNumberDeleteService(
        ShopPhoneNumberService shopPhoneNumberService,
        ShopPhoneNumberLoadPort shopPhoneNumberLoadPort,
        ShopOwnershipValidator shopOwnershipValidator
    ) {
        this.shopPhoneNumberService = shopPhoneNumberService;
        this.shopPhoneNumberLoadPort = shopPhoneNumberLoadPort;
        this.shopOwnershipValidator = shopOwnershipValidator;
    }

    @Override
    public void deletePhoneNumber(ShopPhoneNumberDeleteCommand command) {
        Long ceoId = command.ceoId();
        Long phoneNumberId = command.phoneNumberId();

        ShopId shopId = shopPhoneNumberLoadPort.findShopIdById(phoneNumberId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND));
        shopOwnershipValidator.validateOwnershipForUpdate(ceoId, shopId.value());

        ShopChangeActor actor = ShopChangeActor.ceo(ceoId);
        shopPhoneNumberService.deletePhoneNumber(shopId, phoneNumberId, actor);
    }
}
