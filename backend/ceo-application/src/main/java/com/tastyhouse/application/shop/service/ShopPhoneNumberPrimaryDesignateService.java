package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberPrimaryDesignateCommand;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberPrimaryDesignateUseCase;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberLoadPort;

@Service
@Transactional
class ShopPhoneNumberPrimaryDesignateService implements ShopPhoneNumberPrimaryDesignateUseCase {

    private final ShopPhoneNumberService shopPhoneNumberService;
    private final ShopPhoneNumberLoadPort shopPhoneNumberLoadPort;
    private final ShopOwnershipValidator shopOwnershipValidator;

    public ShopPhoneNumberPrimaryDesignateService(
        ShopPhoneNumberService shopPhoneNumberService,
        ShopPhoneNumberLoadPort shopPhoneNumberLoadPort,
        ShopOwnershipValidator shopOwnershipValidator
    ) {
        this.shopPhoneNumberService = shopPhoneNumberService;
        this.shopPhoneNumberLoadPort = shopPhoneNumberLoadPort;
        this.shopOwnershipValidator = shopOwnershipValidator;
    }

    @Override
    public void designatePrimary(ShopPhoneNumberPrimaryDesignateCommand command) {
        Long ceoId = command.ceoId();
        Long phoneNumberId = command.phoneNumberId();

        ShopId shopId = shopPhoneNumberLoadPort.findShopIdById(phoneNumberId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND));
        shopOwnershipValidator.validateOwnershipForUpdate(ceoId, shopId.value());

        ShopChangeActor actor = ShopChangeActor.ceo(ceoId);
        shopPhoneNumberService.designatePrimary(shopId, phoneNumberId, actor);
    }
}
