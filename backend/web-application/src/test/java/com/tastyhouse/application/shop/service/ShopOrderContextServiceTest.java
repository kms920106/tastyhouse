package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.shared.model.DayType;
import com.tastyhouse.domain.shared.model.OrderMethod;
import com.tastyhouse.domain.shop.model.ScheduledOrderSlot;
import com.tastyhouse.domain.shop.model.ScheduledOrderSlotCalculator;
import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.model.ShopBusinessHour;
import com.tastyhouse.domain.shop.model.ShopDeliveryTipCalculator;
import com.tastyhouse.domain.shop.model.ShopOperatingStatusCalculator;
import com.tastyhouse.domain.shop.model.ShopOrderMethod;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.domain.shop.vo.StationId;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.application.shop.port.out.write.ShopBusinessHourLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryAreaLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryTipLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopOrderMethodLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopSuspensionLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopTemporaryClosureLoadPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class ShopOrderContextServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);
    private static final LocalDateTime BEFORE_OPEN = LocalDateTime.of(2026, 7, 27, 7, 0);
    private static final LocalDateTime FIRST_DELIVERY_SLOT = LocalDateTime.of(2026, 7, 27, 11, 0);

    private ShopOrderContextService service;

    @BeforeEach
    void setUpScheduledDeliveryShop() {
        ShopLoadPort shopLoadPort = mock(ShopLoadPort.class);
        ShopBusinessHourLoadPort businessHourLoadPort = mock(ShopBusinessHourLoadPort.class);
        ShopOrderMethodLoadPort orderMethodLoadPort = mock(ShopOrderMethodLoadPort.class);
        ShopTemporaryClosureLoadPort temporaryClosureLoadPort = mock(ShopTemporaryClosureLoadPort.class);
        ShopSuspensionLoadPort suspensionLoadPort = mock(ShopSuspensionLoadPort.class);
        Shop shop = scheduledOrderShop();
        given(shopLoadPort.findVisibleById(SHOP_ID)).willReturn(Optional.of(shop));
        given(shopLoadPort.findById(SHOP_ID)).willReturn(Optional.of(shop));
        given(businessHourLoadPort.findBusinessHoursByShopId(SHOP_ID.value())).willReturn(List.of(
            ShopBusinessHour.reconstitute(
                1L, SHOP_ID, DayType.DAILY, LocalTime.of(9, 0), LocalTime.of(22, 0), false, false
            )
        ));
        given(orderMethodLoadPort.findOrderMethodsByShopId(SHOP_ID.value()))
            .willReturn(List.of(ShopOrderMethod.reconstitute(1L, SHOP_ID, OrderMethod.DELIVERY)));

        ShopOperatingStatusCalculator operatingStatusCalculator = new ShopOperatingStatusCalculator();
        ShopOperatingStatusService operatingStatusService = new ShopOperatingStatusService(
            shopLoadPort, businessHourLoadPort, orderMethodLoadPort, temporaryClosureLoadPort, suspensionLoadPort,
            operatingStatusCalculator
        );
        service = new ShopOrderContextService(
            shopLoadPort,
            mock(ShopDeliveryAreaLoadPort.class),
            mock(ShopDeliveryTipLoadPort.class),
            new ShopOrderAvailabilityService(operatingStatusService, orderMethodLoadPort),
            new ShopDeliveryTipCalculator(),
            new ScheduledOrderSlotService(
                shopLoadPort, businessHourLoadPort, orderMethodLoadPort, temporaryClosureLoadPort, suspensionLoadPort,
                new ScheduledOrderSlotCalculator(operatingStatusCalculator)
            )
        );
    }

    @Test
    @DisplayName("오픈 전이어도 예약주문용 가게 로드는 통과하고 영업 중인 수령 시각이 확정된다")
    void loadScheduledOrderableShop_passesBeforeOpen_andSlotIsResolved() {
        ShopOrderContextService.OrderableShop shop =
            service.loadScheduledOrderableShop(SHOP_ID, OrderMethod.DELIVERY);

        ScheduledOrderSlot slot = service.resolveScheduledSlot(
            shop, SHOP_ID, OrderMethod.DELIVERY, FIRST_DELIVERY_SLOT, BEFORE_OPEN
        );

        assertThat(slot.startAt()).isEqualTo(FIRST_DELIVERY_SLOT);
    }

    @Test
    @DisplayName("같은 오픈 전 시각의 즉시 주문은 SHOP_NOT_ORDERABLE로 거부한다")
    void loadOrderableShop_rejectsBeforeOpen() {
        assertThatThrownBy(() -> service.loadOrderableShop(SHOP_ID, OrderMethod.DELIVERY, BEFORE_OPEN))
            .isInstanceOf(BusinessException.class)
            .extracting(exception -> ((BusinessException) exception).getErrorCode())
            .isEqualTo(WebErrorCode.SHOP_NOT_ORDERABLE);
    }

    @Test
    @DisplayName("예약주문도 배정되지 않은 방식이면 SHOP_ORDER_METHOD_NOT_SUPPORTED로 거부한다")
    void loadScheduledOrderableShop_rejectsUnassignedOrderMethod() {
        assertThatThrownBy(() -> service.loadScheduledOrderableShop(SHOP_ID, OrderMethod.TAKEOUT))
            .isInstanceOf(BusinessException.class)
            .extracting(exception -> ((BusinessException) exception).getErrorCode())
            .isEqualTo(WebErrorCode.SHOP_ORDER_METHOD_NOT_SUPPORTED);
    }

    private Shop scheduledOrderShop() {
        return Shop.reconstitute(
            1L, null, StationId.of(1L), "가게", BigDecimal.valueOf(37.5), BigDecimal.valueOf(127.0),
            4.5, "도로명", "지번", "02-000-0000", null, null,
            false, false, false, 0, true, false, false, BEFORE_OPEN, BEFORE_OPEN
        );
    }
}
