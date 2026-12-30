package com.tastyhouse.application.product.port.out.write;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ProductLoadPort {

    Optional<Product> findActiveById(ProductId id);

    default Product loadActiveById(ProductId id) {
        return findActiveById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_NOT_FOUND));
    }

    Optional<Product> findActiveByIdForUpdate(ProductId id);

    default Product loadActiveByIdForUpdate(ProductId id) {
        return findActiveByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_NOT_FOUND));
    }

    List<Product> findAllActiveByShopIdAndIdIn(ShopId shopId, List<ProductId> ids);

    List<Product> findAllActiveByShopIdAndIdInForUpdate(ShopId shopId, List<ProductId> ids);

    long countVisibleByShopId(ShopId shopId);

    long countVisibleRepresentativeByShopId(ShopId shopId);

    long countVisibleByShopIdExcluding(ShopId shopId, List<ProductId> excludedIds);

    long countVisibleRepresentativeByShopIdExcluding(ShopId shopId, List<ProductId> excludedIds);

    long countActiveRepresentativeByShopId(ShopId shopId);

    List<Product> findAllActiveSoldOutExpiredBefore(LocalDateTime baseTime);

    boolean existsActiveByShopIdAndName(ShopId shopId, String name);

    boolean existsActiveByShopIdAndNameAndIdNot(ShopId shopId, String name, ProductId excludedId);

    List<Product> findAllActiveByShopIdAndCategoryId(ShopId shopId, ProductCategoryId productCategoryId);

    List<Product> findAllActiveByShopIdAndCategoryIdForUpdate(ShopId shopId, ProductCategoryId productCategoryId);

    long countActiveByShopIdAndCategoryId(ShopId shopId, ProductCategoryId productCategoryId);

    long countActiveByCategoryId(ProductCategoryId productCategoryId);

    Optional<Product> findByIdIncludingDeleted(ProductId id);

    default Product loadByIdIncludingDeleted(ProductId id) {
        return findByIdIncludingDeleted(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_NOT_FOUND));
    }
}
