package com.tastyhouse.application.product.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductPrice;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductPriceId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductPriceLoadPort {

    Optional<ProductPrice> findById(ProductPriceId id);

    default ProductPrice loadById(ProductPriceId id) {
        return findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND));
    }

    Optional<ProductPrice> findByIdForUpdate(ProductPriceId id);

    default ProductPrice loadByIdForUpdate(ProductPriceId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND));
    }

    List<ProductPrice> findAllByProductId(ProductId productId);

    List<ProductPrice> findAllByProductIdForUpdate(ProductId productId);

    List<ProductPrice> findAllOfActiveProductsByShopId(ShopId shopId);

    List<ProductPrice> findAllOfActiveProductsByShopIdForUpdate(ShopId shopId);
}
