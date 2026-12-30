package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopPhotoCategory;
import com.tastyhouse.domain.shop.model.ShopPhotoCategoryImage;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopPhotoCategoryLoadPort {

    Optional<ShopPhotoCategory> findPhotoCategoryById(Long id);

    default ShopPhotoCategory loadPhotoCategoryById(Long id) {
        return findPhotoCategoryById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_PHOTO_CATEGORY_NOT_FOUND));
    }

    Optional<ShopPhotoCategoryImage> findPhotoCategoryImageById(Long id);

    default ShopPhotoCategoryImage loadPhotoCategoryImageById(Long id) {
        return findPhotoCategoryImageById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_PHOTO_CATEGORY_IMAGE_NOT_FOUND));
    }
}
