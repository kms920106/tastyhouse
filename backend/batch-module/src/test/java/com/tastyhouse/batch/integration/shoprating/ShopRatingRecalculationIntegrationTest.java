package com.tastyhouse.batch.integration.shoprating;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tastyhouse.application.shoprating.port.in.RecalculateShopRatingsUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;

class ShopRatingRecalculationIntegrationTest extends IntegrationTestSupport {

    private static final double STALE_RATING = 0.1;

    @Autowired
    private RecalculateShopRatingsUseCase recalculateShopRatingsUseCase;

    @Test
    @DisplayName("T1 리스너가 놓쳐 어긋난 가게 평점을 배치가 노출 리뷰 평균으로 맞추고, 리뷰가 없는 가게는 NULL로 비운다")
    void recalculateFixesStaleRatings() {
        long reviewedShopId = insertStaleShop("평점이 어긋난 가게");
        long emptyShopId = insertStaleShop("리뷰가 없는 가게");
        fixtures.insertReview(reviewedShopId, 5.0, false);
        fixtures.insertReview(reviewedShopId, 4.0, false);
        fixtures.insertReview(reviewedShopId, 1.0, true);

        recalculateShopRatingsUseCase.recalculateShopRatings();

        assertThat(rating(reviewedShopId)).isEqualTo(4.5);
        assertThat(rating(emptyShopId)).isNull();
    }

    private long insertStaleShop(String name) {
        long shopId = fixtures.insertShop(name);
        jdbc.update("UPDATE SHOP SET rating = ? WHERE id = ?", STALE_RATING, shopId);
        return shopId;
    }

    private Double rating(long shopId) {
        return jdbc.queryForObject("SELECT rating FROM SHOP WHERE id = ?", Double.class, shopId);
    }
}
