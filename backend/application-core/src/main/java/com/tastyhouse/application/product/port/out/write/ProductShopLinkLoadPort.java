package com.tastyhouse.application.product.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.ProductShopLink;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductShopLinkLoadPort {

    Optional<ProductShopLink> findByProductIdAndShopId(ProductId productId, ShopId shopId);

    default ProductShopLink loadByProductIdAndShopId(ProductId productId, ShopId shopId) {
        return findByProductIdAndShopId(productId, shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_SHOP_LINK_NOT_FOUND));
    }

    List<ProductShopLink> findAllByProductId(ProductId productId);

    List<ProductShopLink> findAllByShopId(ShopId shopId);

    boolean existsByProductIdAndShopId(ProductId productId, ShopId shopId);

    long countByProductId(ProductId productId);
}
