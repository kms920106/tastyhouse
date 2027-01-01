package com.tastyhouse.application.productsoldout.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductCommonOption;
import com.tastyhouse.domain.product.model.ProductOption;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.product.vo.ProductCommonOptionId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductOptionGroupId;
import com.tastyhouse.domain.product.vo.ProductOptionId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.write.ProductCommonOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductCommonOptionSavePort;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionSavePort;
import com.tastyhouse.application.product.port.out.write.ProductSavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class ProductSoldOutReleaseSchedulerServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);
    private static final LocalDateTime PAST = LocalDateTime.of(2026, 8, 17, 9, 0);
    private static final LocalDateTime FUTURE = LocalDateTime.of(2999, 1, 1, 0, 0);

    @Test
    @DisplayName("한 건이 실패해도 예외를 삼키고 나머지 건을 계속 처리한다")
    void releaseExpiredSoldOut_continuesAfterFailure() {
        Product failing = soldOutProduct(10L, "실패메뉴");
        Product healthy = soldOutProduct(11L, "정상메뉴");

        ProductPersistenceStub productPersistence =
            new ProductPersistenceStub(List.of(failing, healthy), 10L);
        Fixture fixture = new Fixture(productPersistence,
            new ProductOptionPersistenceStub(List.of()), new ProductCommonOptionPersistenceStub(List.of()));

        assertThatCode(fixture.service::releaseExpiredSoldOut).doesNotThrowAnyException();

        assertThat(productPersistence.saved).containsExactly(healthy);
        assertThat(healthy.isSoldOut()).isFalse();
        assertThat(healthy.getSoldOutUntil()).isNull();
    }

    @Test
    @DisplayName("메뉴·옵션·공통옵션 세 종류를 모두 해제한다")
    void releaseExpiredSoldOut_releasesAllThreeKinds() {
        Product product = soldOutProduct(10L, "떡볶이");
        ProductOption option = soldOutOption();
        ProductCommonOption commonOption = soldOutCommonOption();

        Fixture fixture = new Fixture(
            new ProductPersistenceStub(List.of(product), null),
            new ProductOptionPersistenceStub(List.of(option)),
            new ProductCommonOptionPersistenceStub(List.of(commonOption)));

        fixture.service.releaseExpiredSoldOut();

        assertThat(product.isSoldOut()).isFalse();
        assertThat(product.getSoldOutUntil()).isNull();
        assertThat(option.isSoldOut()).isFalse();
        assertThat(option.getSoldOutUntil()).isNull();
        assertThat(commonOption.isSoldOut()).isFalse();
        assertThat(commonOption.getSoldOutUntil()).isNull();
    }

    @Test
    @DisplayName("대상이 없으면 아무것도 저장하지 않는다")
    void releaseExpiredSoldOut_noTargets_savesNothing() {
        ProductPersistenceStub productPersistence = new ProductPersistenceStub(List.of(), null);
        Fixture fixture = new Fixture(productPersistence,
            new ProductOptionPersistenceStub(List.of()), new ProductCommonOptionPersistenceStub(List.of()));

        fixture.service.releaseExpiredSoldOut();

        assertThat(productPersistence.saved).isEmpty();
    }

    @Test
    @DisplayName("목록을 뽑은 뒤 점주가 품절을 다시 걸었으면 잠근 뒤 재판정해 셋 다 건너뛴다")
    void releaseExpiredSoldOut_skipsWhenNoLongerExpired() {
        Product extendedProduct = soldOutProduct(10L, "떡볶이");
        extendedProduct.markSoldOut(FUTURE);
        ProductOption indefiniteOption = soldOutOption();
        indefiniteOption.markSoldOut(null);
        ProductCommonOption releasedCommonOption = soldOutCommonOption();
        releasedCommonOption.releaseSoldOut();

        ProductPersistenceStub products = new ProductPersistenceStub(
            List.of(soldOutProduct(10L, "떡볶이")), List.of(extendedProduct), null);
        ProductOptionPersistenceStub options = new ProductOptionPersistenceStub(
            List.of(soldOutOption()), List.of(indefiniteOption), new ArrayList<>());
        ProductCommonOptionPersistenceStub commonOptions = new ProductCommonOptionPersistenceStub(
            List.of(soldOutCommonOption()), List.of(releasedCommonOption), new ArrayList<>());

        new Fixture(products, options, commonOptions).service.releaseExpiredSoldOut();

        assertThat(products.lockedIds).containsExactly(10L);
        assertThat(products.saved).isEmpty();
        assertThat(options.saved()).isEmpty();
        assertThat(commonOptions.saved()).isEmpty();
        assertThat(extendedProduct.isSoldOut()).isTrue();
        assertThat(extendedProduct.getSoldOutUntil()).isEqualTo(FUTURE);
        assertThat(indefiniteOption.isSoldOut()).isTrue();
    }

    @Test
    @DisplayName("목록을 뽑은 뒤 삭제된 행은 건너뛰고 다음 건을 처리한다")
    void releaseExpiredSoldOut_skipsDeletedRow() {
        Product deleted = soldOutProduct(10L, "삭제메뉴");
        Product healthy = soldOutProduct(11L, "정상메뉴");
        ProductPersistenceStub products = new ProductPersistenceStub(
            List.of(deleted, healthy), List.of(healthy), null);
        ProductOptionPersistenceStub options = new ProductOptionPersistenceStub(
            List.of(soldOutOption()), List.of(), new ArrayList<>());
        ProductCommonOptionPersistenceStub commonOptions = new ProductCommonOptionPersistenceStub(
            List.of(soldOutCommonOption()), List.of(), new ArrayList<>());

        new Fixture(products, options, commonOptions).service.releaseExpiredSoldOut();

        assertThat(products.lockedIds).containsExactly(10L, 11L);
        assertThat(products.saved).containsExactly(healthy);
        assertThat(options.saved()).isEmpty();
        assertThat(commonOptions.saved()).isEmpty();
    }

    private static Product soldOutProduct(Long id, String name) {
        Product product = Product.reconstitute(
            id, SHOP_ID, ProductCategoryId.of(2L), name, "설명", 10000,
            null, null, 0, false, null, false, null, true, 1, false,
            false, null, false, null, null, null,
            null,
            null, null
        );
        product.markSoldOut(PAST);
        return product;
    }

    private static ProductOption soldOutOption() {
        ProductOption option = ProductOption.reconstitute(
            100L, ProductOptionGroupId.of(20L), "곱빼기", 1000, 1, false, null, true,
            null,
            null
        );
        option.markSoldOut(PAST);
        return option;
    }

    private static ProductCommonOption soldOutCommonOption() {
        ProductCommonOption option = ProductCommonOption.reconstitute(
            200L, ProductOptionGroupId.of(30L), "포크", 0, 1, false, null, true);
        option.markSoldOut(PAST);
        return option;
    }

    private static final class Fixture {

        private final ProductSoldOutReleaseSchedulerService service;

        private Fixture(
            ProductPersistenceStub productPersistence,
            ProductOptionPersistenceStub productOptionPersistence,
            ProductCommonOptionPersistenceStub productCommonOptionPersistence
        ) {
            ProductSoldOutReleaseExecutor executor = new ProductSoldOutReleaseExecutor(
                productPersistence, productPersistence,
                productOptionPersistence, productOptionPersistence,
                productCommonOptionPersistence, productCommonOptionPersistence);
            this.service = new ProductSoldOutReleaseSchedulerService(
                productPersistence, productOptionPersistence, productCommonOptionPersistence, executor);
        }
    }

    private static final class ProductPersistenceStub implements ProductLoadPort, ProductSavePort {

        private final List<Product> expired;
        private final List<Product> current;
        private final Long failingId;
        private final List<Product> saved = new ArrayList<>();
        private final List<Long> lockedIds = new ArrayList<>();

        private ProductPersistenceStub(List<Product> expired, Long failingId) {
            this(expired, expired, failingId);
        }

        private ProductPersistenceStub(List<Product> expired, List<Product> current, Long failingId) {
            this.expired = expired;
            this.current = current;
            this.failingId = failingId;
        }

        @Override
        public Optional<ShopId> findShopIdById(ProductId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Product> findActiveById(ProductId id) {
            return Optional.empty();
        }

        @Override
        public Product save(Product product) {
            if (failingId != null && failingId.equals(product.getId())) {
                throw new IllegalStateException("저장 실패 모사: productId=" + product.getId());
            }
            saved.add(product);
            return product;
        }

        @Override
        public List<Product> findAllActiveByShopIdAndIdIn(ShopId shopId, List<ProductId> ids) {
            return List.of();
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
            return 0L;
        }

        @Override
        public long countVisibleRepresentativeByShopId(ShopId shopId) {
            return 0L;
        }

        @Override
        public long countActiveRepresentativeByShopId(ShopId shopId) {

            throw new UnsupportedOperationException();
        }

        @Override
        public List<Product> findAllActiveSoldOutExpiredBefore(LocalDateTime baseTime) {
            return expired;
        }

        @Override
        public Optional<Product> findByIdIncludingDeleted(ProductId id) {
            return Optional.empty();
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
            lockedIds.add(id.value());
            return current.stream().filter(product -> product.getId().equals(id.value())).findFirst();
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

    private record ProductOptionPersistenceStub(
        List<ProductOption> expired,
        List<ProductOption> current,
        List<ProductOption> saved
    ) implements ProductOptionLoadPort, ProductOptionSavePort {

        private ProductOptionPersistenceStub(List<ProductOption> expired) {
            this(expired, expired, new ArrayList<>());
        }

        @Override
        public Optional<ProductOption> findById(ProductOptionId id) {
            return Optional.empty();
        }

        @Override
        public ProductOption save(ProductOption productOption) {
            saved.add(productOption);
            return productOption;
        }

        @Override
        public List<ProductOption> findAllByIdInForUpdate(List<ProductOptionId> ids) {
            return List.of();
        }

        @Override
        public List<ProductOption> findAllByOptionGroupId(ProductOptionGroupId optionGroupId) {
            return List.of();
        }

        @Override
        public List<ProductOption> findAllSoldOutExpiredBefore(LocalDateTime baseTime) {
            return expired;
        }

        @Override
        public Optional<ProductOption> findByIdForUpdate(ProductOptionId id) {
            return current.stream().filter(option -> option.getId().equals(id.value())).findFirst();
        }

        @Override
        public List<ProductOption> findAllByOptionGroupIdForUpdate(ProductOptionGroupId optionGroupId) {
            throw new UnsupportedOperationException();
        }
    }

    private record ProductCommonOptionPersistenceStub(
        List<ProductCommonOption> expired,
        List<ProductCommonOption> current,
        List<ProductCommonOption> saved
    ) implements ProductCommonOptionLoadPort, ProductCommonOptionSavePort {

        private ProductCommonOptionPersistenceStub(List<ProductCommonOption> expired) {
            this(expired, expired, new ArrayList<>());
        }

        @Override
        public Optional<ProductCommonOption> findById(ProductCommonOptionId id) {
            return Optional.empty();
        }

        @Override
        public ProductCommonOption save(ProductCommonOption productCommonOption) {
            saved.add(productCommonOption);
            return productCommonOption;
        }

        @Override
        public List<ProductCommonOption> findAllByIdInForUpdate(List<ProductCommonOptionId> ids) {
            return List.of();
        }

        @Override
        public List<ProductCommonOption> findAllByOptionGroupIdForUpdate(ProductOptionGroupId optionGroupId) {
            return List.of();
        }

        @Override
        public List<ProductCommonOption> findAllSoldOutExpiredBefore(LocalDateTime baseTime) {
            return expired;
        }

        @Override
        public Optional<ProductCommonOption> findByIdForUpdate(ProductCommonOptionId id) {
            return current.stream().filter(option -> option.getId().equals(id.value())).findFirst();
        }
    }
}
