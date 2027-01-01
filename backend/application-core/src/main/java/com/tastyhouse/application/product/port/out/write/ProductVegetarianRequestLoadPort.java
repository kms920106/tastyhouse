package com.tastyhouse.application.product.port.out.write;

import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductVegetarianRequest;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductVegetarianRequestId;
import com.tastyhouse.domain.shared.model.ApprovalStatus;

public interface ProductVegetarianRequestLoadPort {

    Optional<ProductVegetarianRequest> findById(ProductVegetarianRequestId id);

    Optional<ProductVegetarianRequest> findByIdForUpdate(ProductVegetarianRequestId id);

    boolean existsByProductIdAndStatus(ProductId productId, ApprovalStatus status);
}
