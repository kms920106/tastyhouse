package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.model.ShopNotice;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.in.ShopHolidayClosureUpdateCommand;
import com.tastyhouse.application.shop.port.in.ShopMinOrderAmountUpdateCommand;
import com.tastyhouse.application.shop.port.in.ShopNoticeExposureChangeCommand;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberCreateCommand;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberDeleteCommand;
import com.tastyhouse.application.shop.port.in.ShopPhoneNumberPrimaryDesignateCommand;
import com.tastyhouse.application.shop.port.in.ShopScheduledOrderUpdateCommand;
import com.tastyhouse.application.shop.port.in.ShopStatusUpdateCommand;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ShopOwnershipLockUsageTest {

    private static final Long CEO_ID = 7L;
    private static final Long SHOP_ID = 12L;
    private static final Long PHONE_NUMBER_ID = 30L;
    private static final Long NOTICE_ID = 40L;

    private ShopOwnershipValidator validator;
    private ShopLifecycleService lifecycleService;
    private ShopPhoneNumberRegistryService phoneNumberRegistryService;
    private ShopPhoneNumberLoadPort phoneNumberLoadPort;

    @BeforeEach
    void setUp() {
        validator = mock(ShopOwnershipValidator.class);
        lifecycleService = mock(ShopLifecycleService.class);
        phoneNumberRegistryService = mock(ShopPhoneNumberRegistryService.class);
        phoneNumberLoadPort = mock(ShopPhoneNumberLoadPort.class);
        when(validator.validateOwnershipForUpdate(CEO_ID, SHOP_ID)).thenReturn(shop());
        when(phoneNumberLoadPort.findShopIdById(PHONE_NUMBER_ID)).thenReturn(Optional.of(ShopId.of(SHOP_ID)));
    }

    @AfterEach
    void onlyLockingOwnershipCheckIsUsed() {
        verify(validator).validateOwnershipForUpdate(CEO_ID, SHOP_ID);
        verifyNoMoreInteractions(validator);
    }

    @Test
    @DisplayName("최소주문금액 변경은 잠금 소유권 검사를 쓴다")
    void minOrderAmountUpdate() {
        new ShopMinOrderAmountUpdateService(mock(ShopSavePort.class), validator, mock(ShopChangeHistoryRecorder.class))
            .updateMinOrderAmount(new ShopMinOrderAmountUpdateCommand(CEO_ID, SHOP_ID, 15_000));
    }

    @Test
    @DisplayName("예약주문 설정 변경은 잠금 소유권 검사를 쓴다")
    void scheduledOrderUpdate() {
        new ShopScheduledOrderUpdateService(mock(ShopSavePort.class), validator, mock(ShopChangeHistoryRecorder.class))
            .updateScheduledOrder(new ShopScheduledOrderUpdateCommand(CEO_ID, SHOP_ID, true));
    }

    @Test
    @DisplayName("노출 상태 변경은 잠금 소유권 검사를 쓴다")
    void statusUpdate() {
        new ShopStatusUpdateService(lifecycleService, validator)
            .updateStatus(new ShopStatusUpdateCommand(CEO_ID, SHOP_ID, "HIDDEN"));
    }

    @Test
    @DisplayName("공휴일 휴무 변경은 잠금 소유권 검사를 쓴다")
    void holidayClosureUpdate() {
        new ShopHolidayClosureUpdateService(lifecycleService, validator)
            .updateHolidayClosure(new ShopHolidayClosureUpdateCommand(CEO_ID, SHOP_ID, true));
    }

    @Test
    @DisplayName("전화번호 추가는 잠금 소유권 검사를 쓴다")
    void phoneNumberCreate() {
        new ShopPhoneNumberCreateService(phoneNumberRegistryService, validator)
            .addPhoneNumber(new ShopPhoneNumberCreateCommand(CEO_ID, SHOP_ID, "02-1234-5678", false));
    }

    @Test
    @DisplayName("전화번호 삭제는 잠금 소유권 검사를 쓴다")
    void phoneNumberDelete() {
        new ShopPhoneNumberDeleteService(phoneNumberRegistryService, phoneNumberLoadPort, validator)
            .deletePhoneNumber(ShopPhoneNumberDeleteCommand.of(CEO_ID, PHONE_NUMBER_ID));
    }

    @Test
    @DisplayName("대표번호 지정은 잠금 소유권 검사를 쓴다")
    void phoneNumberPrimaryDesignate() {
        new ShopPhoneNumberPrimaryDesignateService(phoneNumberRegistryService, phoneNumberLoadPort, validator)
            .designatePrimary(ShopPhoneNumberPrimaryDesignateCommand.of(CEO_ID, PHONE_NUMBER_ID));
    }

    @Test
    @DisplayName("공지 노출 변경은 잠금 소유권 검사를 쓴다")
    void noticeExposureChange() {
        ShopNoticeOwnerReader noticeOwnerReader = mock(ShopNoticeOwnerReader.class);
        when(noticeOwnerReader.loadOwnedNoticeForUpdate(SHOP_ID, NOTICE_ID)).thenReturn(mock(ShopNotice.class));

        new ShopNoticeOwnerExposureChangeService(
            mock(ShopNoticeExposureService.class), noticeOwnerReader, validator, mock(ShopChangeHistoryRecorder.class)
        ).changeExposure(new ShopNoticeExposureChangeCommand(CEO_ID, SHOP_ID, NOTICE_ID, true));
    }

    private static Shop shop() {
        return Shop.reconstitute(
            SHOP_ID, CeoId.of(CEO_ID), null, "맛있는 분식",
            BigDecimal.valueOf(37.497942), BigDecimal.valueOf(127.027621), 4.5,
            "서울시 송파구 위례성대로 10", "서울시 송파구 방이동 44-1", "02-1234-5678",
            null, null, false, false, false, 10000, false, false, false, null, null
        );
    }
}
