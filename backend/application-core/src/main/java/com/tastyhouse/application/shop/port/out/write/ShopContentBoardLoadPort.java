package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopContentBoard;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopContentBoardLoadPort {

    Optional<ShopContentBoard> findById(Long id);

    default ShopContentBoard loadById(Long id) {
        return findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_CONTENT_BOARD_NOT_FOUND));
    }

    Optional<ShopContentBoard> findByIdForUpdate(Long id);

    default ShopContentBoard loadByIdForUpdate(Long id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_CONTENT_BOARD_NOT_FOUND));
    }

    long countByShopId(Long shopId);
}
