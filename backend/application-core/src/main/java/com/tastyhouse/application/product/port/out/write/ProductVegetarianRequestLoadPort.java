package com.tastyhouse.application.product.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductVegetarianRequest;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductVegetarianRequestId;
import com.tastyhouse.domain.shared.model.ApprovalStatus;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductVegetarianRequestLoadPort {

    Optional<ProductVegetarianRequest> findById(ProductVegetarianRequestId id);

    Optional<ProductVegetarianRequest> findByIdForUpdate(ProductVegetarianRequestId id);

    default ProductVegetarianRequest loadByIdForUpdate(ProductVegetarianRequestId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_VEGETARIAN_REQUEST_NOT_FOUND));
    }

    boolean existsByProductIdAndStatus(ProductId productId, ApprovalStatus status);
}
