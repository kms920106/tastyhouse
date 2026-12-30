package com.tastyhouse.application.product.port.out.write;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductOption;
import com.tastyhouse.domain.product.vo.ProductOptionGroupId;
import com.tastyhouse.domain.product.vo.ProductOptionId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductOptionLoadPort {

    Optional<ProductOption> findById(ProductOptionId id);

    Optional<ProductOption> findByIdForUpdate(ProductOptionId id);

    default ProductOption loadByIdForUpdate(ProductOptionId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_OPTION_NOT_FOUND));
    }

    List<ProductOption> findAllByIdInForUpdate(List<ProductOptionId> ids);

    List<ProductOption> findAllByOptionGroupId(ProductOptionGroupId optionGroupId);

    List<ProductOption> findAllByOptionGroupIdForUpdate(ProductOptionGroupId optionGroupId);

    List<ProductOption> findAllSoldOutExpiredBefore(LocalDateTime baseTime);
}
