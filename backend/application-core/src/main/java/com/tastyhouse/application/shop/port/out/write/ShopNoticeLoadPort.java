package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopNotice;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopNoticeLoadPort {

    Optional<ShopNotice> findByIdForUpdate(Long id);

    default ShopNotice loadByIdForUpdate(Long id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOTICE_NOT_FOUND));
    }

    List<Long> findExposedIdsByShopId(ShopId shopId);

    List<ShopNotice> findAllByIdInForUpdate(List<Long> ids);
}
