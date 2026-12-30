package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopSuspension;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopSuspensionLoadPort {

    List<ShopSuspension> findByShopId(Long shopId);

    Optional<ShopSuspension> findById(Long id);

    default ShopSuspension loadById(Long id) {
        return findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_SUSPENSION_NOT_FOUND));
    }
}
