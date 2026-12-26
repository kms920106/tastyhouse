package com.tastyhouse.application.product.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.product.model.ProductOption;
import com.tastyhouse.domain.product.model.ProductOptionGroup;
import com.tastyhouse.domain.product.model.ProductOptionGroupLink;
import com.tastyhouse.domain.product.model.ProductOptionGroupMergeEntryType;
import com.tastyhouse.domain.product.model.ProductOptionGroupMergeHistory;
import com.tastyhouse.domain.product.model.ProductOptionSelectionRule;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductOptionGroupId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupLinkLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupMergeHistorySavePort;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupSavePort;
import com.tastyhouse.application.product.port.out.write.ProductOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.CeoErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

@Service
class ProductOptionGroupMergeService {

    private final ProductOptionGroupLoadPort optionGroupLoadPort;
    private final ProductOptionGroupSavePort optionGroupSavePort;
    private final ProductOptionLoadPort optionLoadPort;
    private final ProductOptionSavePort optionSavePort;
    private final ProductOptionGroupLinkLoadPort linkLoadPort;
    private final ProductOptionGroupLinkService linkService;
    private final ProductOptionGroupMergeHistorySavePort mergeHistorySavePort;

    public ProductOptionGroupMergeService(
        ProductOptionGroupLoadPort optionGroupLoadPort,
        ProductOptionGroupSavePort optionGroupSavePort,
        ProductOptionLoadPort optionLoadPort,
        ProductOptionSavePort optionSavePort,
        ProductOptionGroupLinkLoadPort linkLoadPort,
        ProductOptionGroupLinkService linkService,
        ProductOptionGroupMergeHistorySavePort mergeHistorySavePort
    ) {
        this.optionGroupLoadPort = optionGroupLoadPort;
        this.optionGroupSavePort = optionGroupSavePort;
        this.optionLoadPort = optionLoadPort;
        this.optionSavePort = optionSavePort;
        this.linkLoadPort = linkLoadPort;
        this.linkService = linkService;
        this.mergeHistorySavePort = mergeHistorySavePort;
    }

    public Long merge(
        ShopId shopId,
        ProductOptionGroupId baseOptionGroupId,
        List<ProductOptionGroupId> targetOptionGroupIds,
        ProductOptionGroupMergeEntryType entryType,
        CeoId actorCeoId
    ) {
        List<Long> targetIds = distinctTargetIds(baseOptionGroupId, targetOptionGroupIds);

        Map<Long, ProductOptionGroup> lockedGroups = loadGroupsForUpdate(baseOptionGroupId.value(), targetIds);
        ProductOptionGroup base = lockedGroupOf(lockedGroups, baseOptionGroupId.value());
        List<ProductOptionGroup> targets = targetIds.stream()
            .map(targetId -> lockedGroupOf(lockedGroups, targetId))
            .toList();

        validateNotHidden(base);
        targets.forEach(this::validateNotHidden);

        Map<Long, List<ProductOptionGroupLink>> linksByGroupId = loadLinks(base, targets);
        validateSingleShop(shopId, linksByGroupId);
        validateNoSharedProduct(base, targets, linksByGroupId);
        validateSameGroupType(base, targets);
        validateBaseSelectable(base);

        return applyMerge(shopId, base, targets, linksByGroupId, entryType, actorCeoId);
    }

    private List<Long> distinctTargetIds(
        ProductOptionGroupId baseOptionGroupId,
        List<ProductOptionGroupId> targetOptionGroupIds
    ) {
        if (targetOptionGroupIds == null || targetOptionGroupIds.isEmpty()) {
            throw new ApplicationException(CeoErrorCode.PRODUCT_OPTION_GROUP_MERGE_TARGET_EMPTY);
        }

        Set<Long> unique = new LinkedHashSet<>();
        targetOptionGroupIds.stream()
            .filter(Objects::nonNull)
            .forEach(id -> unique.add(id.value()));

        if (unique.contains(baseOptionGroupId.value())) {
            throw new ApplicationException(CeoErrorCode.PRODUCT_OPTION_GROUP_MERGE_BASE_INCLUDED);
        }
        if (unique.isEmpty()) {
            throw new ApplicationException(CeoErrorCode.PRODUCT_OPTION_GROUP_MERGE_TARGET_EMPTY);
        }
        return List.copyOf(unique);
    }

    private Map<Long, ProductOptionGroup> loadGroupsForUpdate(Long baseOptionGroupId, List<Long> targetIds) {
        List<ProductOptionGroupId> groupIds = new ArrayList<>();
        groupIds.add(ProductOptionGroupId.of(baseOptionGroupId));
        targetIds.forEach(targetId -> groupIds.add(ProductOptionGroupId.of(targetId)));

        Map<Long, ProductOptionGroup> byId = new LinkedHashMap<>();
        for (ProductOptionGroup group : optionGroupLoadPort.findAllByIdInForUpdate(groupIds)) {
            byId.put(group.getId(), group);
        }
        return byId;
    }

    private ProductOptionGroup lockedGroupOf(Map<Long, ProductOptionGroup> lockedGroups, Long optionGroupId) {
        ProductOptionGroup group = lockedGroups.get(optionGroupId);
        if (group == null) {
            throw new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND);
        }
        return group;
    }

    private void validateNotHidden(ProductOptionGroup group) {
        if (!group.isVisible()) {
            throw new ApplicationException(CeoErrorCode.PRODUCT_OPTION_GROUP_MERGE_HIDDEN_TARGET);
        }
    }

    private Map<Long, List<ProductOptionGroupLink>> loadLinks(
        ProductOptionGroup base,
        List<ProductOptionGroup> targets
    ) {
        List<ProductOptionGroupId> groupIds = new ArrayList<>();
        groupIds.add(base.getProductOptionGroupId());
        targets.forEach(group -> groupIds.add(group.getProductOptionGroupId()));

        Map<Long, List<ProductOptionGroupLink>> byGroupId = new LinkedHashMap<>();
        for (ProductOptionGroupLink link : linkLoadPort.findAllByOptionGroupIdIn(groupIds)) {
            byGroupId.computeIfAbsent(link.getOptionGroupId().value(), key -> new ArrayList<>()).add(link);
        }

        for (ProductOptionGroupId groupId : groupIds) {
            if (byGroupId.getOrDefault(groupId.value(), List.of()).isEmpty()) {
                throw new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND);
            }
        }
        return byGroupId;
    }

    private void validateSingleShop(ShopId shopId, Map<Long, List<ProductOptionGroupLink>> linksByGroupId) {
        for (Long groupId : linksByGroupId.keySet()) {
            ShopId owner = linkService.findOwningShopId(ProductOptionGroupId.of(groupId));
            if (owner == null) {
                throw new ResourceNotFoundException(ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND);
            }
            if (!owner.equals(shopId)) {
                throw new ApplicationException(CeoErrorCode.PRODUCT_OPTION_GROUP_SHOP_MISMATCH);
            }
        }
    }

    private void validateNoSharedProduct(
        ProductOptionGroup base,
        List<ProductOptionGroup> targets,
        Map<Long, List<ProductOptionGroupLink>> linksByGroupId
    ) {
        List<ProductOptionGroup> all = new ArrayList<>();
        all.add(base);
        all.addAll(targets);

        Map<Long, Long> ownerGroupIdByProductId = new LinkedHashMap<>();
        for (ProductOptionGroup group : all) {
            Long groupId = group.getId();
            for (ProductOptionGroupLink link : linksByGroupId.getOrDefault(groupId, List.of())) {
                Long productId = link.getProductId().value();
                Long previous = ownerGroupIdByProductId.putIfAbsent(productId, groupId);
                if (previous != null && !previous.equals(groupId)) {
                    throw new ApplicationException(CeoErrorCode.PRODUCT_OPTION_GROUP_MERGE_SAME_PRODUCT_LINKED);
                }
            }
        }
    }

    private void validateSameGroupType(ProductOptionGroup base, List<ProductOptionGroup> targets) {
        for (ProductOptionGroup target : targets) {
            if (target.getGroupType() != base.getGroupType()) {
                throw new ApplicationException(CeoErrorCode.PRODUCT_OPTION_GROUP_MERGE_TYPE_MISMATCH);
            }
        }
    }

    private void validateBaseSelectable(ProductOptionGroup base) {
        List<ProductOption> baseOptions =
            optionLoadPort.findAllByOptionGroupIdForUpdate(base.getProductOptionGroupId());
        long selectable = baseOptions.stream().filter(ProductOptionSelectionRule::selectable).count();
        if (selectable < ProductOptionSelectionRule.minRemaining(base)) {
            throw new DomainException(DomainErrorCode.PRODUCT_OPTION_MIN_SELECT_VIOLATION);
        }
    }

    private Long applyMerge(
        ShopId shopId,
        ProductOptionGroup base,
        List<ProductOptionGroup> targets,
        Map<Long, List<ProductOptionGroupLink>> linksByGroupId,
        ProductOptionGroupMergeEntryType entryType,
        CeoId actorCeoId
    ) {
        for (ProductOptionGroup target : targets) {
            List<ProductId> productIds = linksByGroupId.getOrDefault(target.getId(), List.of()).stream()
                .map(ProductOptionGroupLink::getProductId)
                .toList();
            linkService.relink(productIds, target.getProductOptionGroupId(), base.getProductOptionGroupId());

            hideOptionsOf(target);
            target.hide();
            optionGroupSavePort.save(target);

            mergeHistorySavePort.save(ProductOptionGroupMergeHistory.of(
                shopId,
                base.getProductOptionGroupId(),
                target.getProductOptionGroupId(),
                target.getName(),
                entryType,
                actorCeoId
            ));
        }
        return base.getId();
    }

    private void hideOptionsOf(ProductOptionGroup target) {
        for (ProductOption option : optionLoadPort.findAllByOptionGroupIdForUpdate(target.getProductOptionGroupId())) {
            if (!option.isVisible()) {
                continue;
            }
            option.hide();
            optionSavePort.save(option);
        }
    }
}
