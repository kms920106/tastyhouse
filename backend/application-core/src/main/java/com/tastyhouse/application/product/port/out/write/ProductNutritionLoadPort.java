package com.tastyhouse.application.product.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductNutrition;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductNutritionLoadPort {

    Optional<ProductNutrition> findByProductId(ProductId productId);

    default ProductNutrition loadByProductId(ProductId productId) {
        return findByProductId(productId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_NUTRITION_NOT_FOUND));
    }
}
