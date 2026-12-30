package com.tastyhouse.application.product.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.product.model.ProductImage;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductImageLoadPort {

    UploadedFileId findRepresentativeImageFileId(ProductId productId);

    Optional<ProductImage> findById(Long id);

    default ProductImage loadById(Long id) {
        return findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_IMAGE_NOT_FOUND));
    }

    List<ProductImage> findAllByProductId(ProductId productId);
}
