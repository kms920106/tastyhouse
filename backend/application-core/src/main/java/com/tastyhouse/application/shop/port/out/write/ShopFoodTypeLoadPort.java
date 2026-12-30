package com.tastyhouse.application.shop.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopFoodTypeCategory;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopFoodTypeLoadPort {

    Optional<ShopFoodTypeCategory> findFoodTypeCategoryById(Long id);

    default ShopFoodTypeCategory loadFoodTypeCategoryById(Long id) {
        return findFoodTypeCategoryById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_FOOD_TYPE_CATEGORY_NOT_FOUND));
    }
}
