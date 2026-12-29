package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopOrderNotice;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopOrderNoticeLoadPort {

    Optional<ShopOrderNotice> findByShopIdForUpdate(ShopId shopId);

    default ShopOrderNotice loadByShopIdForUpdate(ShopId shopId) {
        return findByShopIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_ORDER_NOTICE_NOT_FOUND));
    }
}
