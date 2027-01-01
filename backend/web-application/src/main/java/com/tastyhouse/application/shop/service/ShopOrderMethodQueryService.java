package com.tastyhouse.application.shop.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.shared.model.OrderMethod;
import com.tastyhouse.domain.shop.model.OrderUnavailableReason;
import com.tastyhouse.domain.shop.model.ShopOperatingStatusResult;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.in.ShopOrderMethodQueryUseCase;
import com.tastyhouse.application.shop.port.out.ShopBasicInfoQueryPort;
import com.tastyhouse.application.shop.port.out.ShopOrderMethodItemResult;
import com.tastyhouse.application.shop.port.out.ShopOrderMethodResult;

@Service
@Transactional(readOnly = true)
class ShopOrderMethodQueryService implements ShopOrderMethodQueryUseCase {

    private final ShopVisibleReader shopVisibleReader;
    private final ShopBasicInfoQueryPort shopBasicInfoQueryPort;
    private final ShopOperatingStatusService shopOperatingStatusService;
    private final ScheduledOrderSlotService scheduledOrderSlotService;

    public ShopOrderMethodQueryService(
        ShopVisibleReader shopVisibleReader,
        ShopBasicInfoQueryPort shopBasicInfoQueryPort,
        ShopOperatingStatusService shopOperatingStatusService,
        ScheduledOrderSlotService scheduledOrderSlotService
    ) {
        this.shopVisibleReader = shopVisibleReader;
        this.shopBasicInfoQueryPort = shopBasicInfoQueryPort;
        this.shopOperatingStatusService = shopOperatingStatusService;
        this.scheduledOrderSlotService = scheduledOrderSlotService;
    }

    @Override
    public List<ShopOrderMethodItemResult> getShopOrderMethods(Long shopId) {
        shopVisibleReader.findVisibleShop(shopId);

        LocalDateTime now = LocalDateTime.now();
        Map<OrderMethod, ShopOperatingStatusResult> availabilities =
            shopOperatingStatusService.findOrderMethodAvailabilities(shopId, now);
        Set<OrderMethod> schedulableOrderMethods =
            scheduledOrderSlotService.findSchedulableOrderMethods(ShopId.of(shopId), now);

        return ShopCodeDescriptions.ofOrderMethods(shopBasicInfoQueryPort.findOrderMethods(shopId)).stream()
            .map(dto -> {
                OrderMethod orderMethod = OrderMethod.valueOf(dto.orderMethod());
                return toShopOrderMethodItemResult(
                    dto, availabilities.get(orderMethod), schedulableOrderMethods.contains(orderMethod)
                );
            })
            .toList();
    }

    private ShopOrderMethodItemResult toShopOrderMethodItemResult(
        ShopOrderMethodResult dto,
        ShopOperatingStatusResult availability,
        boolean scheduledOrderable
    ) {
        OrderUnavailableReason reason = availability == null ? null : availability.unavailableReason();
        return new ShopOrderMethodItemResult(
            dto.orderMethod(),
            dto.orderMethodDisplayName(),
            availability != null && availability.isOpen(),
            reason == null ? null : reason.name(),
            reason == null ? null : reason.getDisplayName(),
            scheduledOrderable
        );
    }
}
