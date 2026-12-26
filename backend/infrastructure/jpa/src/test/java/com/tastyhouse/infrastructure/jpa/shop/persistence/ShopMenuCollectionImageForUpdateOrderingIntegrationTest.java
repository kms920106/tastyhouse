package com.tastyhouse.infrastructure.jpa.shop.persistence;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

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

import com.tastyhouse.domain.shop.model.ShopMenuCollectionImage;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.out.write.ShopMenuCollectionImageLoadPort;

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
@Import(ShopMenuCollectionImagePersistenceAdapter.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ShopMenuCollectionImageForUpdateOrderingIntegrationTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);

    @Container
    @ServiceConnection
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));

    @Autowired
    private ShopMenuCollectionImageLoadPort imageLoadPort;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM SHOP_MENU_COLLECTION_IMAGE WHERE id > 0");
        tx = new TransactionTemplate(transactionManager);
    }

    @Test
    @DisplayName("id 순과 정렬 순이 반대인 메뉴모음 이미지를 잠가서 읽어도 점주가 정한 정렬 순서로 돌려준다")
    void imagesKeepSortOrder() {
        long last = insertImage(2);
        long middle = insertImage(1);
        long first = insertImage(0);

        List<Long> locked = tx.execute(status -> imageLoadPort.findAllByShopIdForUpdate(SHOP_ID).stream()
            .map(ShopMenuCollectionImage::getId)
            .toList());

        assertThat(locked).containsExactly(first, middle, last);
    }

    private long insertImage(int sort) {
        GeneratedKeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO SHOP_MENU_COLLECTION_IMAGE (shop_id, image_file_id, sort, status, created_at, updated_at)
                VALUES (?, 1, ?, 'APPROVED', NOW(), NOW())
                """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, SHOP_ID.value());
            statement.setInt(2, sort);
            return statement;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    @SpringBootConfiguration
    @EnableJpaAuditing
    @EntityScan(basePackageClasses = ShopMenuCollectionImageJpaEntity.class)
    @EnableJpaRepositories(basePackageClasses = ShopMenuCollectionImageJpaRepository.class)
    static class ShopMenuCollectionImageTestConfig {

        @Bean
        JPAQueryFactory jpaQueryFactory(EntityManager entityManager) {
            return new JPAQueryFactory(entityManager);
        }
    }
}
