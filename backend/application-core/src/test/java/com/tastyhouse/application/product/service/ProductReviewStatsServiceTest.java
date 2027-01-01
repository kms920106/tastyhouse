package com.tastyhouse.application.product.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.ProductReviewStatisticsPort;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductSavePort;

import static org.assertj.core.api.Assertions.assertThat;

class ProductReviewStatsServiceTest {

    private static final Long PRODUCT_ID = 7L;

    @Test
    @DisplayName("메뉴 평가 평균을 소수점 첫째 자리로 반올림해 반영하고 평가 수를 갱신한다")
    void updateReviewStats_roundsAverageToTenth() {
        ProductPersistenceStub repository = new ProductPersistenceStub(product());
        ProductReviewStatisticsPortStub port = new ProductReviewStatisticsPortStub(12L, 4.266666);
        ProductReviewStatsService service = new ProductReviewStatsService(repository, repository, port);

        service.updateReviewStats(PRODUCT_ID);

        assertThat(repository.saved).hasSize(1);
        assertThat(repository.saved.getFirst().getRating()).isEqualTo(4.3);
        assertThat(repository.saved.getFirst().getReviewCount()).isEqualTo(12);
    }

    @Test
    @DisplayName("메뉴 평가가 없으면 평점을 null로 둔다(0.0이 아니다 — '평점 0점'과 구분)")
    void updateReviewStats_nullRatingWhenNoMenuReview() {
        ProductPersistenceStub repository = new ProductPersistenceStub(product());
        ProductReviewStatisticsPortStub port = new ProductReviewStatisticsPortStub(0L, null);
        ProductReviewStatsService service = new ProductReviewStatsService(repository, repository, port);

        service.updateReviewStats(PRODUCT_ID);

        assertThat(repository.saved.getFirst().getRating()).isNull();
        assertThat(repository.saved.getFirst().getReviewCount()).isZero();
    }

    @Test
    @DisplayName("평가 수가 null이면 0으로 반영한다")
    void updateReviewStats_treatsNullCountAsZero() {
        ProductPersistenceStub repository = new ProductPersistenceStub(product());
        ProductReviewStatisticsPortStub port = new ProductReviewStatisticsPortStub(null, 4.0);
        ProductReviewStatsService service = new ProductReviewStatsService(repository, repository, port);

        service.updateReviewStats(PRODUCT_ID);

        assertThat(repository.saved.getFirst().getReviewCount()).isZero();
    }

    @Test
    @DisplayName("상품이 없으면(이미 삭제됨) 조용히 넘어가고 저장하지 않는다")
    void updateReviewStats_skipsWhenProductMissing() {
        ProductPersistenceStub repository = new ProductPersistenceStub(null);
        ProductReviewStatisticsPortStub port = new ProductReviewStatisticsPortStub(5L, 4.0);
        ProductReviewStatsService service = new ProductReviewStatsService(repository, repository, port);

        service.updateReviewStats(PRODUCT_ID);

        assertThat(repository.saved).isEmpty();
    }

    private Product product() {
        return Product.reconstitute(
            PRODUCT_ID,
            ShopId.of(1L),
            ProductCategoryId.of(2L),
            "황금올리브치킨",
            "바삭한 치킨",
            20000,
            null,
            null,
            0,
            true,
            1,
            false,
            null,
            true,
            0,
            false,
            false,
            null,
            false,
            null,
            null,
            null,
            null,
            null,
            null
        );
    }

    private static final class ProductPersistenceStub implements ProductLoadPort, ProductSavePort {

        private final Product product;
        private final List<Product> saved = new ArrayList<>();

        private ProductPersistenceStub(Product product) {
            this.product = product;
        }

        @Override
        public Optional<ShopId> findShopIdById(ProductId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<Product> findActiveByIdForUpdate(ProductId id) {
            return Optional.ofNullable(product);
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
            return List.of();
        }

        @Override
        public Product save(Product product) {
            saved.add(product);
            return product;
        }

        @Override
        public Optional<Product> findByIdIncludingDeleted(ProductId id) {
            return Optional.ofNullable(product);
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
        public Optional<Product> findActiveById(ProductId id) {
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

    private record ProductReviewStatisticsPortStub(
        Long count,
        Double averageRating
    ) implements ProductReviewStatisticsPort {

        @Override
        public Long countVisibleMenuReviewsByProductId(Long productId) {
            return count;
        }

        @Override
        public Double getAverageMenuRatingByProductId(Long productId) {
            return averageRating;
        }
    }
}
