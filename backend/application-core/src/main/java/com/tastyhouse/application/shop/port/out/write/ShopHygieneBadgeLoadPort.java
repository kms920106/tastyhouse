package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopHygieneBadge;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopHygieneBadgeLoadPort {

    Optional<ShopHygieneBadge> findById(Long id);

    default ShopHygieneBadge loadById(Long id) {
        return findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_HYGIENE_BADGE_NOT_FOUND));
    }
}
