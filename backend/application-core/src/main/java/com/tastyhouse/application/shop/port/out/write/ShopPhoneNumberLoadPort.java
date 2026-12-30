package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopPhoneNumber;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopPhoneNumberLoadPort {

    List<ShopPhoneNumber> findByShopId(Long shopId);

    Optional<ShopId> findShopIdById(Long id);

    default ShopId loadShopIdById(Long id) {
        return findShopIdById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND));
    }

    List<ShopPhoneNumber> findAllByShopIdForUpdate(ShopId shopId);
}
