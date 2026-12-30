package com.tastyhouse.application.product.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductImageChangeRequest;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductImageChangeRequestId;
import com.tastyhouse.domain.shared.model.ApprovalStatus;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductImageChangeRequestLoadPort {

    Optional<ProductImageChangeRequest> findById(ProductImageChangeRequestId id);

    Optional<ProductImageChangeRequest> findByIdForUpdate(ProductImageChangeRequestId id);

    default ProductImageChangeRequest loadByIdForUpdate(ProductImageChangeRequestId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_IMAGE_CHANGE_REQUEST_NOT_FOUND));
    }

    boolean existsByProductIdAndStatus(ProductId productId, ApprovalStatus status);
}
