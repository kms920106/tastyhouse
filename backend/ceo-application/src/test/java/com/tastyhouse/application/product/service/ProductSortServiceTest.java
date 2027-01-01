package com.tastyhouse.application.product.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductCategory;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.write.ProductCategoryLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductCategorySavePort;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.CeoErrorCode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductSortServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);

    @Test
    @DisplayName("메뉴그룹 순서는 id 배열 순서대로 0..N-1로 정규화된다")
    void reorderCategories_normalizesToZeroBased() {
        Fixture fixture = new Fixture();
        fixture.addCategory(100L, 0);
        fixture.addCategory(101L, 1);
        fixture.addCategory(102L, 2);

        fixture.service.reorderCategories(SHOP_ID, List.of(
            ProductCategoryId.of(102L), ProductCategoryId.of(100L), ProductCategoryId.of(101L)));

        assertThat(fixture.category(102L).getSort()).isZero();
        assertThat(fixture.category(100L).getSort()).isEqualTo(1);
        assertThat(fixture.category(101L).getSort()).isEqualTo(2);
    }

    @Test
    @DisplayName("★ 요청 집합이 현재 집합과 다르면 거부한다 — 다른 탭에서 추가·삭제된 stale 요청 방어")
    void reorderCategories_setMismatch_rejected() {
        Fixture fixture = new Fixture();
        fixture.addCategory(100L, 0);
        fixture.addCategory(101L, 1);

        assertThatThrownBy(() -> fixture.service.reorderCategories(SHOP_ID,
            List.of(ProductCategoryId.of(100L))))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(CeoErrorCode.PRODUCT_CATEGORY_ORDER_TARGET_MISMATCH);
    }

    @Test
    @DisplayName("그룹 내 메뉴 순서도 0..N-1로 정규화된다")
    void reorderProducts_normalizesToZeroBased() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, 100L, 0);
        fixture.addProduct(11L, 100L, 1);

        fixture.service.reorderProducts(SHOP_ID, ProductCategoryId.of(100L),
            List.of(ProductId.of(11L), ProductId.of(10L)));

        assertThat(fixture.product(11L).getSort()).isZero();
        assertThat(fixture.product(10L).getSort()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ 미분류 메뉴 목록(productCategoryId = null)도 재정렬 대상이다")
    void reorderProducts_uncategorized_isSupported() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, null, 0);
        fixture.addProduct(11L, null, 1);

        fixture.addProduct(12L, 100L, 0);

        fixture.service.reorderProducts(SHOP_ID, null, List.of(ProductId.of(11L), ProductId.of(10L)));

        assertThat(fixture.product(11L).getSort()).isZero();
        assertThat(fixture.product(10L).getSort()).isEqualTo(1);
        assertThat(fixture.product(12L).getSort()).isZero();
    }

    @Test
    @DisplayName("메뉴 순서 요청 집합이 현재와 다르면 거부한다")
    void reorderProducts_setMismatch_rejected() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, 100L, 0);
        fixture.addProduct(11L, 100L, 1);

        assertThatThrownBy(() -> fixture.service.reorderProducts(SHOP_ID, ProductCategoryId.of(100L),
            List.of(ProductId.of(10L))))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.PRODUCT_ORDER_TARGET_MISMATCH);
    }

    @Test
    @DisplayName("메뉴를 다른 그룹으로 옮기고 도착 그룹의 순서를 요청대로 정규화한다")
    void relocateProducts_movesAndOrdersTarget() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, 100L, 0);
        fixture.addProduct(20L, 200L, 0);

        fixture.service.relocateProducts(SHOP_ID, ProductCategoryId.of(200L),
            List.of(ProductId.of(10L)),
            List.of(ProductId.of(10L), ProductId.of(20L)));

        assertThat(fixture.product(10L).getProductCategoryId().value()).isEqualTo(200L);
        assertThat(fixture.product(10L).getSort()).isZero();
        assertThat(fixture.product(20L).getSort()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ 출발 그룹의 sort도 0..N-1로 재정규화된다 — 빠져나간 자리에 구멍을 남기지 않는다")
    void relocateProducts_renumbersSourceGroup() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, 100L, 0);
        fixture.addProduct(11L, 100L, 1);
        fixture.addProduct(12L, 100L, 2);

        fixture.service.relocateProducts(SHOP_ID, ProductCategoryId.of(200L),
            List.of(ProductId.of(11L)),
            List.of(ProductId.of(11L)));

        assertThat(fixture.product(10L).getSort()).isZero();
        assertThat(fixture.product(12L).getSort()).isEqualTo(1);
    }

    @Test
    @DisplayName("미분류에서 그룹으로 옮기면 미분류 목록도 재정규화된다")
    void relocateProducts_renumbersUncategorizedSource() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, null, 0);
        fixture.addProduct(11L, null, 1);
        fixture.addProduct(12L, null, 2);

        fixture.service.relocateProducts(SHOP_ID, ProductCategoryId.of(200L),
            List.of(ProductId.of(11L)),
            List.of(ProductId.of(11L)));

        assertThat(fixture.product(10L).getSort()).isZero();
        assertThat(fixture.product(12L).getSort()).isEqualTo(1);
    }

    @Test
    @DisplayName("그룹에서 미분류로 옮길 수 있다(targetProductCategoryId = null)")
    void relocateProducts_toUncategorized() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, 100L, 0);

        fixture.service.relocateProducts(SHOP_ID, null,
            List.of(ProductId.of(10L)),
            List.of(ProductId.of(10L)));

        assertThat(fixture.product(10L).getProductCategoryId()).isNull();
        assertThat(fixture.product(10L).getSort()).isZero();
    }

    @Test
    @DisplayName("이동 대상이 도착 순서 목록에 없으면 거부한다")
    void relocateProducts_movedNotInTargetOrder_rejected() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, 100L, 0);
        fixture.addProduct(20L, 200L, 0);

        assertThatThrownBy(() -> fixture.service.relocateProducts(SHOP_ID, ProductCategoryId.of(200L),
            List.of(ProductId.of(10L)),
            List.of(ProductId.of(20L))))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.PRODUCT_ORDER_TARGET_MISMATCH);
    }

    @Test
    @DisplayName("도착 순서 목록이 (도착 그룹 ∪ 이동 대상)과 다르면 거부한다")
    void relocateProducts_targetSetMismatch_rejected() {
        Fixture fixture = new Fixture();
        fixture.addProduct(10L, 100L, 0);
        fixture.addProduct(20L, 200L, 0);
        fixture.addProduct(21L, 200L, 1);

        assertThatThrownBy(() -> fixture.service.relocateProducts(SHOP_ID, ProductCategoryId.of(200L),
            List.of(ProductId.of(10L)),
            List.of(ProductId.of(10L), ProductId.of(20L))))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.PRODUCT_ORDER_TARGET_MISMATCH);
    }

    @Test
    @DisplayName("이동 대상이 비어 있으면 요청 전체를 거절한다")
    void relocateProducts_emptyMoved_rejected() {
        Fixture fixture = new Fixture();

        assertThatThrownBy(() -> fixture.service.relocateProducts(SHOP_ID, ProductCategoryId.of(200L),
            List.of(), List.of()))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.PRODUCT_AVAILABILITY_TARGET_EMPTY);
    }

    private static final class Fixture {

        private final Map<Long, Product> products = new LinkedHashMap<>();
        private final Map<Long, ProductCategory> categories = new LinkedHashMap<>();
        private final ProductSortService service;

        private Fixture() {
            StubProductPersistence stubProductPersistence = new StubProductPersistence(products);
            StubProductCategoryPersistence stubProductCategoryPersistence = new StubProductCategoryPersistence(categories);
            this.service = new ProductSortService(
                stubProductPersistence,
                stubProductPersistence, stubProductCategoryPersistence, stubProductCategoryPersistence);
        }

        private void addProduct(Long id, Long categoryId, Integer sort) {
            products.put(id, Product.reconstitute(
                id, SHOP_ID, categoryId == null ? null : ProductCategoryId.of(categoryId),
                "메뉴" + id, null, 10000, null, null, 0,
                false, null, false, null, true, sort,
                false, false, null, false, null, null, null, null, null, null
            ));
        }

        private void addCategory(Long id, Integer sort) {
            categories.put(id, ProductCategory.reconstitute(id, SHOP_ID, "그룹" + id, null, sort, true));
        }

        private Product product(Long id) {
            return products.get(id);
        }

        private ProductCategory category(Long id) {
            return categories.get(id);
        }
    }

    private record StubProductPersistence(Map<Long, Product> products) implements ProductLoadPort, ProductSavePort {

        @Override
        public Optional<ShopId> findShopIdById(ProductId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Product> findAllActiveByShopIdAndCategoryIdForUpdate(ShopId shopId, ProductCategoryId productCategoryId) {
            Long target = productCategoryId == null ? null : productCategoryId.value();
            return products.values().stream()
                .filter(product -> {
                    Long actual = product.getProductCategoryId() == null
                        ? null : product.getProductCategoryId().value();
                    return java.util.Objects.equals(actual, target);
                })
                .sorted(Comparator.comparing(Product::getSort,
                    Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        }

        @Override
        public List<Product> findAllActiveByShopIdAndIdInForUpdate(ShopId shopId, List<ProductId> ids) {
            return ids.stream()
                .map(id -> products.get(id.value()))
                .filter(java.util.Objects::nonNull)
                .toList();
        }

        @Override
        public Product save(Product product) {
            return product;
        }

        @Override
        public Optional<Product> findActiveById(ProductId id) {
            return Optional.ofNullable(products.get(id.value()));
        }

        @Override
        public Optional<Product> findByIdIncludingDeleted(ProductId id) {
            return findActiveById(id);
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
        public long countActiveByCategoryId(ProductCategoryId productCategoryId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Product> findActiveByIdForUpdate(ProductId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Product> findAllActiveByShopIdAndIdIn(ShopId shopId, List<ProductId> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<Product> findAllActiveByShopIdAndCategoryId(ShopId shopId, ProductCategoryId productCategoryId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public long countActiveByShopIdAndCategoryId(ShopId shopId, ProductCategoryId productCategoryId) {
            throw new UnsupportedOperationException();
        }
    }

    private record StubProductCategoryPersistence(Map<Long, ProductCategory> categories)
        implements ProductCategoryLoadPort, ProductCategorySavePort {

        @Override
        public List<ProductCategory> findAllByShopId(ShopId shopId) {
            return categories.values().stream()
                .sorted(Comparator.comparing(ProductCategory::getSort,
                    Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        }

        @Override
        public ProductCategory save(ProductCategory productCategory) {
            return productCategory;
        }

        @Override
        public Optional<ProductCategory> findById(ProductCategoryId id) {
            return Optional.ofNullable(categories.get(id.value()));
        }

        @Override
        public List<ProductCategory> findCategoriesByNameAndShopId(String name, ShopId shopId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void delete(ProductCategory productCategory) {
            categories.remove(productCategory.getId());
        }
    }
}
