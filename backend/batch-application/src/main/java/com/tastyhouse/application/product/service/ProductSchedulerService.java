package com.tastyhouse.application.product.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tastyhouse.application.crawling.bbq.BbqOptionGroupRegistration;
import com.tastyhouse.application.crawling.bbq.BbqOptionRegistration;
import com.tastyhouse.application.crawling.bbq.BbqProductSyncService;
import com.tastyhouse.application.crawling.bbq.BbqService;
import com.tastyhouse.application.crawling.bbq.port.out.BbqProductSubOptionResponse;
import com.tastyhouse.application.crawling.bbq.port.out.SubOptionItemDetailResponse;
import com.tastyhouse.application.product.port.in.SyncProductOptionsUseCase;
import com.tastyhouse.application.product.port.out.ProductBbqSyncTargetResult;

@Service
class ProductSchedulerService implements SyncProductOptionsUseCase {

    private static final Logger log = LoggerFactory.getLogger(ProductSchedulerService.class);

    private final BbqService bbqService;
    private final BbqProductSyncService bbqProductSyncService;

    public ProductSchedulerService(BbqService bbqService, BbqProductSyncService bbqProductSyncService) {
        this.bbqService = bbqService;
        this.bbqProductSyncService = bbqProductSyncService;
    }

    @Override
    public void crawlAndSaveProductOptions() {
        Optional<ProductBbqSyncTargetResult> targetOpt = bbqProductSyncService.findFirstOptionSyncTarget();
        if (targetOpt.isEmpty()) {
            log.debug("옵션 동기화가 필요한 상품이 없습니다.");
            return;
        }

        ProductBbqSyncTargetResult target = targetOpt.get();
        log.info("상품 옵션 크롤링 시작: productId={}, bbqMenuId={}", target.productId(), target.bbqMenuId());

        List<BbqOptionGroupRegistration> optionGroups = crawlOptionGroups(target);
        bbqProductSyncService.syncOptions(target.productId(), optionGroups);

        log.info("상품 옵션 저장 완료: productId={}", target.productId());
    }

    private List<BbqOptionGroupRegistration> crawlOptionGroups(ProductBbqSyncTargetResult target) {
        List<BbqProductSubOptionResponse> subOptions = bbqService.getMenuSubOptions(target.bbqMenuId());

        if (subOptions.isEmpty()) {
            log.info(
                "서브 옵션이 없어 기본 옵션 그룹 및 옵션 저장: productId={}, 상품명={}",
                target.productId(),
                target.productName()
            );
            return List.of(BbqOptionGroupRegistration.of(
                target.productId(),
                "기본 선택",
                false,
                false,
                0,
                1,
                0,
                List.of(BbqOptionRegistration.of(target.productName(), 0, false, true))
            ));
        }

        List<BbqOptionGroupRegistration> optionGroups = new ArrayList<>();
        for (int i = 0; i < subOptions.size(); i++) {
            BbqProductSubOptionResponse subOption = subOptions.get(i);

            optionGroups.add(BbqOptionGroupRegistration.of(
                target.productId(),
                subOption.subOptionTitle(),
                subOption.requiredSelectCount() != null && subOption.requiredSelectCount() > 0,
                subOption.maxSelectCount() != null && subOption.maxSelectCount() > 1,
                subOption.requiredSelectCount(),
                toMaxSelect(subOption.maxSelectCount()),
                i,
                toOptionRegistrations(subOption)
            ));
        }
        return optionGroups;
    }

    private static Integer toMaxSelect(Integer maxSelectCount) {
        return maxSelectCount == null || maxSelectCount < 1 ? null : maxSelectCount;
    }

    private List<BbqOptionRegistration> toOptionRegistrations(BbqProductSubOptionResponse subOption) {
        if (subOption.subOptionItemDetailResponseList() == null) {
            return List.of();
        }
        return subOption.subOptionItemDetailResponseList().stream()
            .map(this::toOptionRegistration)
            .toList();
    }

    private BbqOptionRegistration toOptionRegistration(SubOptionItemDetailResponse itemDetail) {
        boolean priceMissing = itemDetail.addPrice() == null;
        if (priceMissing) {
            log.warn("추가 금액이 없는 옵션을 비노출로 저장: bbqOptionId={}, 옵션명={}", itemDetail.id(), itemDetail.itemTitle());
        }
        return BbqOptionRegistration.of(
            itemDetail.itemTitle(),
            priceMissing ? 0 : itemDetail.addPrice(),
            itemDetail.soldOut(),
            !itemDetail.hidden() && !priceMissing
        );
    }
}
