package com.tastyhouse.application.product.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductCategory;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductCategoryLoadPort {

    Optional<ProductCategory> findById(ProductCategoryId id);

    default ProductCategory loadById(ProductCategoryId id) {
        return findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_CATEGORY_NOT_FOUND));
    }

    List<ProductCategory> findCategoriesByNameAndShopId(String name, ShopId shopId);

    List<ProductCategory> findAllByShopId(ShopId shopId);
}
