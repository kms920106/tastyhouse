package com.tastyhouse.application.product.service;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.tastyhouse.application.crawling.bbq.BbqOptionGroupRegistration;
import com.tastyhouse.application.crawling.bbq.BbqOptionRegistration;
import com.tastyhouse.application.crawling.bbq.BbqProductSyncService;
import com.tastyhouse.application.crawling.bbq.BbqService;
import com.tastyhouse.application.crawling.bbq.port.out.BbqProductSubOptionResponse;
import com.tastyhouse.application.crawling.bbq.port.out.SubOptionItemDetailResponse;
import com.tastyhouse.application.product.port.out.ProductBbqSyncTargetResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductSchedulerServiceTest {

    private static final long PRODUCT_ID = 1L;
    private static final long BBQ_MENU_ID = 10L;
    private static final String PRODUCT_NAME = "황금올리브";

    private final BbqService bbqService = mock(BbqService.class);
    private final BbqProductSyncService bbqProductSyncService = mock(BbqProductSyncService.class);
    private final ProductSchedulerService service = new ProductSchedulerService(bbqService, bbqProductSyncService);

    @Test
    @DisplayName("외부 최대 선택 개수 0과 음수는 비움으로 바꾸고 비움과 1 이상은 그대로 저장에 넘긴다")
    void crawlAndSaveProductOptions_convertsMaxSelectBelowOneToNull() {
        List<BbqOptionGroupRegistration> optionGroups = crawl(List.of(
            subOption("최대 0", 0),
            subOption("최대 음수", -1),
            subOption("최대 비움", null),
            subOption("최대 3", 3)
        ));

        assertThat(optionGroups)
            .extracting(BbqOptionGroupRegistration::maxSelect)
            .containsExactly(null, null, null, 3);
        assertThat(optionGroups)
            .extracting(BbqOptionGroupRegistration::multipleSelect)
            .containsExactly(false, false, false, true);
    }

    @Test
    @DisplayName("외부가 숨긴 옵션은 비노출로, 숨기지 않은 옵션은 노출로 저장에 넘긴다")
    void crawlAndSaveProductOptions_invertsHiddenToVisible() {
        List<BbqOptionRegistration> options = crawlOptions(
            SubOptionItemDetailResponse.from(11L, "치즈볼", 5_000, false, false),
            SubOptionItemDetailResponse.from(12L, "단종 메뉴", 3_000, false, true)
        );

        assertThat(options).containsExactly(
            BbqOptionRegistration.of("치즈볼", 5_000, false, true),
            BbqOptionRegistration.of("단종 메뉴", 3_000, false, false)
        );
    }

    @Test
    @DisplayName("추가 금액이 없는 옵션은 0원·비노출로, 추가 금액이 0인 옵션은 0원·노출로 저장에 넘긴다")
    void crawlAndSaveProductOptions_hidesOptionWithoutPrice() {
        List<BbqOptionRegistration> options = crawlOptions(
            SubOptionItemDetailResponse.from(11L, "가격 누락", null, false, false),
            SubOptionItemDetailResponse.from(12L, "한마리", 0, false, false)
        );

        assertThat(options).containsExactly(
            BbqOptionRegistration.of("가격 누락", 0, false, false),
            BbqOptionRegistration.of("한마리", 0, false, true)
        );
    }

    @Test
    @DisplayName("외부에 옵션이 없는 메뉴는 메뉴 이름과 같은 0원 옵션 하나를 노출로 저장에 넘긴다")
    void crawlAndSaveProductOptions_savesVisibleDefaultOption() {
        List<BbqOptionGroupRegistration> optionGroups = crawl(List.of());

        assertThat(optionGroups).singleElement().satisfies(group -> {
            assertThat(group.name()).isEqualTo("기본 선택");
            assertThat(group.options()).containsExactly(BbqOptionRegistration.of(PRODUCT_NAME, 0, false, true));
        });
    }

    private List<BbqOptionRegistration> crawlOptions(SubOptionItemDetailResponse... items) {
        return crawl(List.of(BbqProductSubOptionResponse.from(1L, "사이드 추가선택", 0, 3, List.of(items))))
            .getFirst()
            .options();
    }

    private List<BbqOptionGroupRegistration> crawl(List<BbqProductSubOptionResponse> subOptions) {
        when(bbqProductSyncService.findFirstOptionSyncTarget())
            .thenReturn(Optional.of(new ProductBbqSyncTargetResult(PRODUCT_ID, BBQ_MENU_ID, PRODUCT_NAME)));
        when(bbqService.getMenuSubOptions(BBQ_MENU_ID)).thenReturn(subOptions);

        service.crawlAndSaveProductOptions();

        ArgumentCaptor<List<BbqOptionGroupRegistration>> optionGroups = ArgumentCaptor.captor();
        verify(bbqProductSyncService).syncOptions(eq(PRODUCT_ID), optionGroups.capture());
        return optionGroups.getValue();
    }

    private static BbqProductSubOptionResponse subOption(String title, Integer maxSelectCount) {
        return BbqProductSubOptionResponse.from(1L, title, 0, maxSelectCount, List.of());
    }
}
