package com.tastyhouse.application.product.service;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.tastyhouse.application.crawling.bbq.BbqOptionGroupRegistration;
import com.tastyhouse.application.crawling.bbq.BbqProductSyncService;
import com.tastyhouse.application.crawling.bbq.BbqService;
import com.tastyhouse.application.crawling.bbq.port.out.BbqProductSubOptionResponse;
import com.tastyhouse.application.product.port.out.ProductBbqSyncTargetResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductSchedulerServiceTest {

    private static final long PRODUCT_ID = 1L;
    private static final long BBQ_MENU_ID = 10L;

    private final BbqService bbqService = mock(BbqService.class);
    private final BbqProductSyncService bbqProductSyncService = mock(BbqProductSyncService.class);
    private final ProductSchedulerService service = new ProductSchedulerService(bbqService, bbqProductSyncService);

    @Test
    @DisplayName("외부 최대 선택 개수 0과 음수는 비움으로 바꾸고 비움과 1 이상은 그대로 저장에 넘긴다")
    void crawlAndSaveProductOptions_convertsMaxSelectBelowOneToNull() {
        when(bbqProductSyncService.findFirstOptionSyncTarget())
            .thenReturn(Optional.of(new ProductBbqSyncTargetResult(PRODUCT_ID, BBQ_MENU_ID, "황금올리브")));
        when(bbqService.getMenuSubOptions(BBQ_MENU_ID)).thenReturn(List.of(
            subOption("최대 0", 0),
            subOption("최대 음수", -1),
            subOption("최대 비움", null),
            subOption("최대 3", 3)
        ));

        service.crawlAndSaveProductOptions();

        ArgumentCaptor<List<BbqOptionGroupRegistration>> optionGroups = ArgumentCaptor.captor();
        verify(bbqProductSyncService).syncOptions(eq(PRODUCT_ID), optionGroups.capture());
        assertThat(optionGroups.getValue())
            .extracting(BbqOptionGroupRegistration::maxSelect)
            .containsExactly(null, null, null, 3);
        assertThat(optionGroups.getValue())
            .extracting(BbqOptionGroupRegistration::multipleSelect)
            .containsExactly(false, false, false, true);
    }

    private static BbqProductSubOptionResponse subOption(String title, Integer maxSelectCount) {
        return BbqProductSubOptionResponse.from(1L, title, 0, maxSelectCount, List.of());
    }
}
