package com.tastyhouse.infrastructure.jpa.shop.persistence;

import java.sql.PreparedStatement;
import java.sql.Statement;

import com.querydsl.core.types.dsl.BooleanExpression;
import com.querydsl.jpa.impl.JPAQueryFactory;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopRatingSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;
import com.tastyhouse.infrastructure.jpa.review.persistence.QReviewJpaEntity;

import static com.tastyhouse.infrastructure.jpa.review.persistence.QReviewJpaEntity.reviewJpaEntity;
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
@Import({ShopRatingPersistenceAdapter.class, ShopPersistenceAdapter.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ShopRatingPersistenceAdapterIntegrationTest {

    private static final double STALE_RATING = 4.5;
    private static final String REVIEW_QUERY_PREDICATES =
        "com.tastyhouse.infrastructure.jpa.review.query.ReviewQueryPredicates";

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private ShopRatingSavePort shopRatingSavePort;

    @Autowired
    private ShopLoadPort shopLoadPort;

    @Autowired
    private ShopSavePort shopSavePort;

    @Autowired
    private JPAQueryFactory queryFactory;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx;
    private long shopId;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM REVIEW WHERE id > 0");
        jdbc.update("DELETE FROM SHOP WHERE id > 0");
        tx = new TransactionTemplate(transactionManager);
        shopId = insertShop("평점 재계산 가게");
    }

    @Test
    @DisplayName("숨김·사장님만보기 리뷰를 빼고 평균을 내며, 대상은 손님 노출 조건(visibleToCustomer)과 같다")
    void syncRatingCountsOnlyVisibleReviews() throws ClassNotFoundException {
        insertReview(shopId, 4.0, false, false);
        insertReview(shopId, 3.0, false, false);
        insertReview(shopId, 1.0, true, false);
        insertReview(shopId, 2.0, false, true);
        insertReview(shopId, 1.5, true, true);

        syncRating(shopId);

        assertThat(rating(shopId)).isEqualTo(3.5);
        assertThat(rating(shopId)).isEqualTo(averageOfVisibleToCustomer());
    }

    @Test
    @DisplayName("손님에게 보이는 리뷰가 없으면 남아 있던 평점을 NULL로 비운다")
    void syncRatingClearsWhenNoVisibleReview() {
        insertReview(shopId, 1.0, true, false);

        syncRating(shopId);

        assertThat(rating(shopId)).isNull();
    }

    @ParameterizedTest
    @CsvSource({"3.0, 3.5, 3.3", "3.2, 3.5, 3.4", "3.0, 3.4, 3.2", "4.3, 4.4, 4.4"})
    @DisplayName("소수 둘째 자리가 5면 올림하고, 상품 평점의 Math.round와 결과가 같다")
    void syncRatingRoundsHalfUp(double first, double second, double expected) {
        insertReview(shopId, first, false, false);
        insertReview(shopId, second, false, false);

        syncRating(shopId);

        assertThat(rating(shopId)).isEqualTo(expected);
        assertThat(rating(shopId)).isEqualTo(Math.round((first + second) / 2 * 10.0) / 10.0);
    }

    @Test
    @DisplayName("한 가게만 다시 계산하면 다른 가게의 평점은 그대로다")
    void syncRatingLeavesOtherShops() {
        long otherShopId = insertShop("건드리지 않는 가게");
        insertReview(shopId, 2.0, false, false);
        insertReview(otherShopId, 1.0, false, false);

        syncRating(shopId);

        assertThat(rating(shopId)).isEqualTo(2.0);
        assertThat(rating(otherShopId)).isEqualTo(STALE_RATING);
    }

    @Test
    @DisplayName("전체를 다시 계산해도 가게마다 자기 리뷰의 평균만 들어가고, 리뷰가 없는 가게는 NULL이 된다")
    void syncAllRatingsKeepsShopsApart() {
        long otherShopId = insertShop("평점이 낮은 가게");
        long emptyShopId = insertShop("리뷰가 없는 가게");
        insertReview(shopId, 5.0, false, false);
        insertReview(shopId, 4.0, false, false);
        insertReview(otherShopId, 1.0, false, false);

        tx.executeWithoutResult(status -> shopRatingSavePort.syncAllRatings());

        assertThat(rating(shopId)).isEqualTo(4.5);
        assertThat(rating(otherShopId)).isEqualTo(1.0);
        assertThat(rating(emptyShopId)).isNull();
    }

    @Test
    @DisplayName("가게를 읽은 뒤 평점이 다시 계산돼도, 가게 저장이 읽어 둔 옛 평점으로 덮지 않는다")
    void shopSaveKeepsRecalculatedRating() {
        Shop staleShop = tx.execute(status -> shopLoadPort.findById(ShopId.of(shopId)).orElseThrow());
        insertReview(shopId, 2.0, false, false);
        syncRating(shopId);

        staleShop.changePhoneNumber("0212345678");
        tx.executeWithoutResult(status -> shopSavePort.save(staleShop));

        assertThat(staleShop.getRating()).isEqualTo(STALE_RATING);
        assertThat(jdbc.queryForObject("SELECT phone_number FROM SHOP WHERE id = ?", String.class, shopId))
            .isEqualTo("0212345678");
        assertThat(rating(shopId)).isEqualTo(2.0);
    }

    private void syncRating(long targetShopId) {
        tx.executeWithoutResult(status -> shopRatingSavePort.syncRating(ShopId.of(targetShopId)));
    }

    private Double averageOfVisibleToCustomer() throws ClassNotFoundException {
        BooleanExpression visibleToCustomer =
            ReflectionTestUtils.invokeMethod(Class.forName(REVIEW_QUERY_PREDICATES), "visibleToCustomer");
        return queryFactory
            .select(reviewJpaEntity.totalRating.avg())
            .from(reviewJpaEntity)
            .where(reviewJpaEntity.shopId.eq(shopId), visibleToCustomer)
            .fetchOne();
    }

    private Double rating(long targetShopId) {
        return jdbc.queryForObject("SELECT rating FROM SHOP WHERE id = ?", Double.class, targetShopId);
    }

    private long insertShop(String name) {
        GeneratedKeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO SHOP (station_id, name, latitude, longitude, rating, created_at, updated_at)
                VALUES (1, ?, 37.5, 127.0, ?, NOW(), NOW())
                """, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, name);
            statement.setDouble(2, STALE_RATING);
            return statement;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    private void insertReview(long targetShopId, double totalRating, boolean hidden, boolean ownerOnly) {
        jdbc.update("""
            INSERT INTO REVIEW (shop_id, product_id, member_id, content, total_rating, is_hidden, is_owner_only,
                                created_at, updated_at)
            VALUES (?, 1, 1, '평점 재계산 리뷰', ?, ?, ?, NOW(), NOW())
            """, targetShopId, totalRating, hidden, ownerOnly);
    }

    @SpringBootConfiguration
    @EnableJpaAuditing
    @EntityScan(basePackageClasses = {ShopJpaEntity.class, QReviewJpaEntity.class})
    @EnableJpaRepositories(basePackageClasses = ShopJpaRepository.class)
    static class ShopRatingTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
