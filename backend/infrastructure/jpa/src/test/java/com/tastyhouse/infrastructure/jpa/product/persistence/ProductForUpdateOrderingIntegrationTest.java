package com.tastyhouse.infrastructure.jpa.product.persistence;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;
import java.util.function.Supplier;

import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductPrice;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceLoadPort;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("integration")
@Testcontainers
@DataJpaTest(properties = {
    "spring.sql.init.mode=always",
    "spring.sql.init.schema-locations=file:${tastyhouse.schema}",
    "spring.jpa.hibernate.ddl-auto=validate",
    "spring.jpa.hibernate.naming.physical-strategy=org.hibernate.boot.model.naming.PhysicalNamingStrategyStandardImpl"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ProductPersistenceAdapter.class, ProductPricePersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ProductForUpdateOrderingIntegrationTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);
    private static final long CATEGORY_ID = 2L;

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private ProductLoadPort productLoadPort;

    @Autowired
    private ProductPriceLoadPort productPriceLoadPort;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        List.of("PRODUCT_PRICE", "PRODUCT_SHOP_LINK", "PRODUCT")
            .forEach(table -> jdbc.update("DELETE FROM " + table + " WHERE id > 0"));
        tx = new TransactionTemplate(transactionManager);
    }

    @Test
    @DisplayName("메뉴그룹의 메뉴를 잠가서 읽어도 점주가 정한 정렬 순서로 돌려준다")
    void categoryProductsKeepSortOrder() {
        long last = insertProduct(CATEGORY_ID, 2);
        long middle = insertProduct(CATEGORY_ID, 1);
        long first = insertProduct(CATEGORY_ID, 0);
        ProductCategoryId categoryId = ProductCategoryId.of(CATEGORY_ID);

        List<Long> plain = productIds(() -> productLoadPort.findAllActiveByShopIdAndCategoryId(SHOP_ID, categoryId));
        List<Long> locked = productIds(
            () -> productLoadPort.findAllActiveByShopIdAndCategoryIdForUpdate(SHOP_ID, categoryId));

        assertThat(plain).containsExactly(first, middle, last);
        assertThat(locked).isEqualTo(plain);
    }

    @Test
    @DisplayName("미분류 메뉴를 잠가서 읽어도 점주가 정한 정렬 순서로 돌려준다")
    void uncategorizedProductsKeepSortOrder() {
        long last = insertProduct(null, 1);
        long first = insertProduct(null, 0);
        insertProduct(CATEGORY_ID, 0);

        List<Long> plain = productIds(() -> productLoadPort.findAllActiveByShopIdAndCategoryId(SHOP_ID, null));
        List<Long> locked = productIds(
            () -> productLoadPort.findAllActiveByShopIdAndCategoryIdForUpdate(SHOP_ID, null));

        assertThat(plain).containsExactly(first, last);
        assertThat(locked).isEqualTo(plain);
    }

    @Test
    @DisplayName("한 메뉴의 가격을 잠가서 읽어도 표시 순서로 돌려준다")
    void productPricesKeepSortOrder() {
        long productId = insertProduct(CATEGORY_ID, 0);
        long last = insertPrice(productId, "곱빼기", 1);
        long first = insertPrice(productId, "보통", 0);

        List<Long> plain = priceIds(() -> productPriceLoadPort.findAllByProductId(ProductId.of(productId)));
        List<Long> locked = priceIds(() -> productPriceLoadPort.findAllByProductIdForUpdate(ProductId.of(productId)));

        assertThat(plain).containsExactly(first, last);
        assertThat(locked).isEqualTo(plain);
    }

    @Test
    @DisplayName("가게 전체 가격을 잠가서 읽어도 메뉴판 순서와 가격 표시 순서로 돌려준다")
    void shopPricesKeepLinkAndPriceSortOrder() {
        long lastProduct = insertProduct(CATEGORY_ID, 0);
        long firstProduct = insertProduct(CATEGORY_ID, 1);
        insertLink(lastProduct, 1);
        insertLink(firstProduct, 0);
        long lastProductLastPrice = insertPrice(lastProduct, "곱빼기", 1);
        long lastProductFirstPrice = insertPrice(lastProduct, "보통", 0);
        long firstProductLastPrice = insertPrice(firstProduct, "곱빼기", 1);
        long firstProductFirstPrice = insertPrice(firstProduct, "보통", 0);

        List<Long> plain = priceIds(() -> productPriceLoadPort.findAllOfActiveProductsByShopId(SHOP_ID));
        List<Long> locked = priceIds(() -> productPriceLoadPort.findAllOfActiveProductsByShopIdForUpdate(SHOP_ID));

        assertThat(plain).containsExactly(
            firstProductFirstPrice, firstProductLastPrice, lastProductFirstPrice, lastProductLastPrice);
        assertThat(locked).isEqualTo(plain);
    }

    private List<Long> productIds(Supplier<List<Product>> loader) {
        return tx.execute(status -> loader.get().stream().map(Product::getId).toList());
    }

    private List<Long> priceIds(Supplier<List<ProductPrice>> loader) {
        return tx.execute(status -> loader.get().stream().map(ProductPrice::getId).toList());
    }

    private long insertProduct(Long categoryId, int sort) {
        return insert("""
            INSERT INTO PRODUCT (shop_id, product_category_id, name, original_price, sort, created_at, updated_at)
            VALUES (?, ?, '메뉴', 10000, ?, NOW(), NOW())
            """, SHOP_ID.value(), categoryId, sort);
    }

    private void insertLink(long productId, int sort) {
        insert("""
            INSERT INTO PRODUCT_SHOP_LINK (product_id, shop_id, sort, created_at, updated_at)
            VALUES (?, ?, ?, NOW(), NOW())
            """, productId, SHOP_ID.value(), sort);
    }

    private long insertPrice(long productId, String priceName, int sort) {
        return insert("""
            INSERT INTO PRODUCT_PRICE (product_id, price_name, delivery_price, sort, created_at, updated_at)
            VALUES (?, ?, 10000, ?, NOW(), NOW())
            """, productId, priceName, sort);
    }

    private long insert(String sql, Object... arguments) {
        GeneratedKeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int index = 0; index < arguments.length; index++) {
                statement.setObject(index + 1, arguments[index]);
            }
            return statement;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    @SpringBootConfiguration
    @EnableJpaAuditing
    @EntityScan(basePackageClasses = ProductJpaEntity.class)
    @EnableJpaRepositories(basePackageClasses = ProductJpaRepository.class)
    static class ProductPersistenceTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
