package com.tastyhouse.application.product.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductOptionGroupLink;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductOptionGroupId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductOptionGroupLinkLoadPort {

    Optional<ProductOptionGroupLink> findByProductIdAndOptionGroupId(
        ProductId productId,
        ProductOptionGroupId optionGroupId
        );

    default ProductOptionGroupLink loadByProductIdAndOptionGroupId(
        ProductId productId,
        ProductOptionGroupId optionGroupId
    ) {
        return findByProductIdAndOptionGroupId(productId, optionGroupId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND));
    }

    List<ProductOptionGroupLink> findAllByProductId(ProductId productId);

    List<ProductOptionGroupLink> findAllByOptionGroupId(ProductOptionGroupId optionGroupId);

    List<ProductOptionGroupLink> findAllByOptionGroupIdIn(List<ProductOptionGroupId> optionGroupIds);

    boolean existsByProductIdAndOptionGroupId(ProductId productId, ProductOptionGroupId optionGroupId);
}
