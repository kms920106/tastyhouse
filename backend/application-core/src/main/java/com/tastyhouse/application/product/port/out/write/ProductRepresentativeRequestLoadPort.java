package com.tastyhouse.application.product.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductRepresentativeRequest;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductRepresentativeRequestId;
import com.tastyhouse.domain.shared.model.ApprovalStatus;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductRepresentativeRequestLoadPort {

    Optional<ProductRepresentativeRequest> findById(ProductRepresentativeRequestId id);

    Optional<ProductRepresentativeRequest> findByIdForUpdate(ProductRepresentativeRequestId id);

    default ProductRepresentativeRequest loadByIdForUpdate(ProductRepresentativeRequestId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_REPRESENTATIVE_REQUEST_NOT_FOUND));
    }

    boolean existsByProductIdAndStatus(ProductId productId, ApprovalStatus status);

    long countByShopIdAndStatus(ShopId shopId, ApprovalStatus status);
}
