package com.tastyhouse.batch.integration.product;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tastyhouse.application.crawling.bbq.port.out.BbqProductSubOptionResponse;
import com.tastyhouse.application.crawling.bbq.port.out.SubOptionItemDetailResponse;
import com.tastyhouse.application.product.port.in.SyncProductOptionsUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

class ProductOptionSyncIntegrationTest extends IntegrationTestSupport {

    private static final long BBQ_MENU_ID = 30_352L;

    @Autowired
    private SyncProductOptionsUseCase syncProductOptionsUseCase;

    private long productId;

    @BeforeEach
    void seedSyncTarget() {
        long shopId = fixtures.insertShop("옵션 수집 테스트 가게");
        productId = fixtures.insertSoldOutProduct(
            shopId, "옵션 수집 메뉴", 20_000, 18_000, LocalDateTime.now().plusDays(1)
        );
        fixtures.insertProductBbq(productId, BBQ_MENU_ID);
    }

    @Test
    @DisplayName("O1 외부가 숨기지 않은 5,000원 옵션은 5,000원·노출로 저장되고 메뉴는 가져옴이 된다")
    void savesExposedOptionAsVisible() {
        crawl(SubOptionItemDetailResponse.from(11L, "치즈볼", 5_000, false, false));

        assertSavedOption("치즈볼", 5_000, true);
        assertOptionsSynced();
    }

    @Test
    @DisplayName("O2 외부가 숨긴 옵션은 비노출로 저장된다(대조: O1)")
    void savesHiddenOptionAsInvisible() {
        crawl(SubOptionItemDetailResponse.from(12L, "단종 메뉴", 5_000, false, true));

        assertSavedOption("단종 메뉴", 5_000, false);
        assertOptionsSynced();
    }

    @Test
    @DisplayName("O3 추가 금액이 없는 옵션은 0원·비노출로 저장되고, 메뉴는 가져옴이 되어 다음 메뉴 수집을 막지 않는다")
    void savesOptionWithoutPriceAsInvisible() {
        crawl(SubOptionItemDetailResponse.from(13L, "가격 누락", null, false, false));

        assertSavedOption("가격 누락", 0, false);
        assertOptionsSynced();
    }

    private void crawl(SubOptionItemDetailResponse item) {
        given(bbqMenuPort.fetchMenuSubOptions(BBQ_MENU_ID))
            .willReturn(List.of(BbqProductSubOptionResponse.from(1L, "사이드 추가선택", 0, 3, List.of(item))));

        syncProductOptionsUseCase.crawlAndSaveProductOptions();
    }

    private void assertSavedOption(String name, int additionalPrice, boolean visible) {
        List<Map<String, Object>> options = jdbc.queryForList(
            "SELECT o.name, o.additional_price, o.is_visible FROM PRODUCT_OPTION o "
                + "JOIN PRODUCT_OPTION_GROUP g ON g.id = o.option_group_id WHERE g.product_id = ?",
            productId
        );
        assertThat(options).singleElement().satisfies(option -> assertThat(option)
            .containsEntry("name", name)
            .containsEntry("additional_price", additionalPrice)
            .containsEntry("is_visible", visible));
    }

    private void assertOptionsSynced() {
        assertThat(jdbc.queryForObject(
            "SELECT is_options_synced FROM PRODUCT_BBQ WHERE product_id = ?", Boolean.class, productId
        )).isTrue();
    }
}
