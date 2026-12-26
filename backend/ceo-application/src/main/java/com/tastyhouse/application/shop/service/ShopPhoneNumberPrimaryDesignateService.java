package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopPhoneNumber;
import com.tastyhouse.application.shared.exception.CeoErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberPrimaryDesignateCommand;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberPrimaryDesignateUseCase;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberLoadPort;

@Service
@Transactional
class ShopPhoneNumberPrimaryDesignateService implements ShopPhoneNumberPrimaryDesignateUseCase {

    private final ShopPhoneNumberRegistryService shopPhoneNumberRegistryService;
    private final ShopPhoneNumberLoadPort shopPhoneNumberLoadPort;
    private final ShopOwnershipValidator shopOwnershipValidator;

    public ShopPhoneNumberPrimaryDesignateService(
        ShopPhoneNumberRegistryService shopPhoneNumberRegistryService,
        ShopPhoneNumberLoadPort shopPhoneNumberLoadPort,
        ShopOwnershipValidator shopOwnershipValidator
    ) {
        this.shopPhoneNumberRegistryService = shopPhoneNumberRegistryService;
        this.shopPhoneNumberLoadPort = shopPhoneNumberLoadPort;
        this.shopOwnershipValidator = shopOwnershipValidator;
    }

    @Override
    public void designatePrimary(ShopPhoneNumberPrimaryDesignateCommand command) {
        Long ceoId = command.ceoId();
        Long phoneNumberId = command.phoneNumberId();

        ShopPhoneNumber phoneNumber = shopPhoneNumberLoadPort.findById(phoneNumberId)
            .orElseThrow(() -> new ResourceNotFoundException(CeoErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND));
        shopOwnershipValidator.validateOwnershipForUpdate(ceoId, phoneNumber.getShopId().value());

        ShopChangeActor actor = ShopChangeActor.ceo(ceoId);
        shopPhoneNumberRegistryService.designatePrimary(phoneNumberId, actor);
    }
}
