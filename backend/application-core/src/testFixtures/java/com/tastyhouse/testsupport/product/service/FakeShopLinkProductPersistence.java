package com.tastyhouse.testsupport.product.service;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductSavePort;

public class FakeShopLinkProductPersistence implements ProductLoadPort, ProductSavePort {

    private final Map<Long, Product> products = new HashMap<>();
    private final Map<Long, Long> visibleCountByShopId = new HashMap<>();

    public void given(Product product) {
        products.put(product.getId(), product);
    }

    public void givenVisibleCount(ShopId shopId, long count) {
        visibleCountByShopId.put(shopId.value(), count);
    }

    @Override
    public Optional<ShopId> findShopIdById(ProductId id) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<Product> findActiveById(ProductId id) {
        return Optional.ofNullable(products.get(id.value()));
    }

    @Override
    public Product save(Product product) {
        return product;
    }

    @Override
    public long countVisibleByShopIdExcluding(ShopId shopId, List<ProductId> excludedIds) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long countVisibleRepresentativeByShopIdExcluding(ShopId shopId, List<ProductId> excludedIds) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long countVisibleByShopId(ShopId shopId) {
        return visibleCountByShopId.getOrDefault(shopId.value(), 0L);
    }

    @Override
    public Optional<Product> findByIdIncludingDeleted(ProductId id) {
        return findActiveById(id);
    }

    @Override
    public List<Product> findAllActiveByShopIdAndIdIn(ShopId shopId, List<ProductId> ids) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long countVisibleRepresentativeByShopId(ShopId shopId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long countActiveRepresentativeByShopId(ShopId shopId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<Product> findAllActiveSoldOutExpiredBefore(LocalDateTime baseTime) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean existsActiveByShopIdAndName(ShopId shopId, String name) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean existsActiveByShopIdAndNameAndIdNot(ShopId shopId, String name, ProductId excludedId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<Product> findAllActiveByShopIdAndCategoryId(ShopId shopId, ProductCategoryId productCategoryId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long countActiveByCategoryId(ProductCategoryId productCategoryId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public Optional<Product> findActiveByIdForUpdate(ProductId id) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<Product> findAllActiveByShopIdAndIdInForUpdate(ShopId shopId, List<ProductId> ids) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<Product> findAllActiveByShopIdAndCategoryIdForUpdate(ShopId shopId, ProductCategoryId productCategoryId) {
        throw new UnsupportedOperationException();
    }

    @Override
    public long countActiveByShopIdAndCategoryId(ShopId shopId, ProductCategoryId productCategoryId) {
        throw new UnsupportedOperationException();
    }
}
