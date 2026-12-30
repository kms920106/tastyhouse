package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Component;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;

@Component
public class ShopOwnershipValidator {

    private final ShopLoadPort shopLoadPort;

    public ShopOwnershipValidator(ShopLoadPort shopLoadPort) {
        this.shopLoadPort = shopLoadPort;
    }

    public Shop validateOwnership(Long ceoId, Long shopId) {
        Shop shop = shopLoadPort.loadById(ShopId.of(shopId));
        requireOwner(shop, ceoId);
        return shop;
    }

    public Shop validateOwnershipForUpdate(Long ceoId, Long shopId) {
        Shop shop = shopLoadPort.loadByIdForUpdate(ShopId.of(shopId));
        requireOwner(shop, ceoId);
        return shop;
    }

    private static void requireOwner(Shop shop, Long ceoId) {
        if (shop.getCeoId() == null || !shop.getCeoId().equals(CeoId.of(ceoId))) {
            throw new ApplicationException(ApplicationErrorCode.SHOP_ACCESS_DENIED);
        }
    }
}
