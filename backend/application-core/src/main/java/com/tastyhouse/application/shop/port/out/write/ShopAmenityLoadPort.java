package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopAmenityCategory;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopAmenityLoadPort {

    Optional<ShopAmenityCategory> findAmenityCategoryById(Long id);

    default ShopAmenityCategory loadAmenityCategoryById(Long id) {
        return findAmenityCategoryById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_AMENITY_CATEGORY_NOT_FOUND));
    }
}
