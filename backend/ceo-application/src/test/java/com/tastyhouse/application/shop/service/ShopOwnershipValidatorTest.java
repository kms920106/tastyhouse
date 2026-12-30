package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShopOwnershipValidatorTest {

    private static final Long SHOP_ID = 12L;
    private static final Long OWNER_CEO_ID = 7L;
    private static final Long OTHER_CEO_ID = 8L;

    private ShopLoadPort shopLoadPort;
    private ShopOwnershipValidator validator;

    @BeforeEach
    void setUp() {
        shopLoadPort = mock(ShopLoadPort.class);
        validator = new ShopOwnershipValidator(shopLoadPort);
    }

    @Test
    @DisplayName("잠금 검사: 가게가 없으면 SHOP_NOT_FOUND로 거부한다")
    void validateOwnershipForUpdate_unknownShop_rejects() {
        when(shopLoadPort.loadByIdForUpdate(ShopId.of(SHOP_ID)))
            .thenThrow(new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));

        assertThatThrownBy(() -> validator.validateOwnershipForUpdate(OWNER_CEO_ID, SHOP_ID))
            .isInstanceOf(ResourceNotFoundException.class)
            .extracting(e -> ((ResourceNotFoundException) e).getErrorCode())
            .isEqualTo(ApplicationErrorCode.SHOP_NOT_FOUND);
    }

    @Test
    @DisplayName("잠금 검사: 점주가 다르거나 회수돼 없으면 SHOP_ACCESS_DENIED로 거부한다")
    void validateOwnershipForUpdate_notOwner_rejects() {
        when(shopLoadPort.loadByIdForUpdate(ShopId.of(SHOP_ID)))
            .thenReturn(shop(CeoId.of(OTHER_CEO_ID)), shop(null));

        assertAccessDenied();
        assertAccessDenied();
    }

    @Test
    @DisplayName("잠금 검사: 소유 점주면 잠금 조회로 읽은 가게를 돌려주고 일반 조회를 쓰지 않는다")
    void validateOwnershipForUpdate_owner_returnsLockedShop() {
        Shop locked = shop(CeoId.of(OWNER_CEO_ID));
        when(shopLoadPort.loadByIdForUpdate(ShopId.of(SHOP_ID))).thenReturn(locked);

        assertThat(validator.validateOwnershipForUpdate(OWNER_CEO_ID, SHOP_ID)).isSameAs(locked);

        verify(shopLoadPort, never()).findById(any());
        verify(shopLoadPort, never()).loadById(any());
    }

    private void assertAccessDenied() {
        assertThatThrownBy(() -> validator.validateOwnershipForUpdate(OWNER_CEO_ID, SHOP_ID))
            .isInstanceOf(ApplicationException.class)
            .extracting(e -> ((ApplicationException) e).getErrorCode())
            .isEqualTo(ApplicationErrorCode.SHOP_ACCESS_DENIED);
    }

    private static Shop shop(CeoId ceoId) {
        return Shop.reconstitute(
            SHOP_ID, ceoId, null, "맛있는 분식",
            BigDecimal.valueOf(37.497942), BigDecimal.valueOf(127.027621), 4.5,
            "서울시 송파구 위례성대로 10", "서울시 송파구 방이동 44-1", "02-1234-5678",
            null, null, false, false, false, 10000, false, false, false, null, null
        );
    }
}
