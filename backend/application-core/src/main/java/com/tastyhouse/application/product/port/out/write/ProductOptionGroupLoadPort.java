package com.tastyhouse.application.product.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductOptionGroup;
import com.tastyhouse.domain.product.vo.ProductOptionGroupId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductOptionGroupLoadPort {

    Optional<ProductOptionGroup> findById(ProductOptionGroupId id);

    default ProductOptionGroup loadById(ProductOptionGroupId id) {
        return findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND));
    }

    Optional<ProductOptionGroup> findByIdForUpdate(ProductOptionGroupId id);

    default ProductOptionGroup loadByIdForUpdate(ProductOptionGroupId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND));
    }

    List<ProductOptionGroup> findAllByIdIn(List<ProductOptionGroupId> ids);

    List<ProductOptionGroup> findAllByIdInForUpdate(List<ProductOptionGroupId> ids);
}
