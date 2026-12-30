package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopRiderGuide;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopRiderGuideLoadPort {

    Optional<ShopRiderGuide> findByShopId(ShopId shopId);

    default ShopRiderGuide loadByShopId(ShopId shopId) {
        return findByShopId(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_RIDER_VISIT_GUIDE_NOT_FOUND));
    }

    Optional<ShopRiderGuide> findByShopIdForUpdate(ShopId shopId);

    default ShopRiderGuide loadByShopIdForUpdate(ShopId shopId) {
        return findByShopIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_RIDER_VISIT_GUIDE_NOT_FOUND));
    }
}
