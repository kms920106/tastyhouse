package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shared.model.ApprovalStatus;
import com.tastyhouse.domain.shop.model.ShopImageChangeRequest;
import com.tastyhouse.domain.shop.model.ShopImageType;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopImageChangeRequestLoadPort {

    Optional<ShopImageChangeRequest> findById(Long id);

    Optional<ShopImageChangeRequest> findByIdForUpdate(Long id);

    default ShopImageChangeRequest loadByIdForUpdate(Long id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_IMAGE_CHANGE_REQUEST_NOT_FOUND));
    }

    boolean existsByShopIdAndImageTypeAndStatus(Long shopId, ShopImageType imageType, ApprovalStatus status);

    boolean existsByShopIdAndStatus(Long shopId, ApprovalStatus status);
}
