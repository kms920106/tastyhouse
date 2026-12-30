package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopMenuCollectionImage;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.domain.shop.vo.ShopMenuCollectionImageId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopMenuCollectionImageLoadPort {

    Optional<ShopMenuCollectionImage> findById(ShopMenuCollectionImageId id);

    Optional<ShopMenuCollectionImage> findByIdForUpdate(ShopMenuCollectionImageId id);

    default ShopMenuCollectionImage loadByIdForUpdate(ShopMenuCollectionImageId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND));
    }

    List<ShopMenuCollectionImage> findAllByShopId(ShopId shopId);

    List<ShopMenuCollectionImage> findAllByShopIdForUpdate(ShopId shopId);
}
