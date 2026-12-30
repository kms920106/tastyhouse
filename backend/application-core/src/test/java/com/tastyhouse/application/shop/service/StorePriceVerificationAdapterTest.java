package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StorePriceVerificationAdapterTest {

    private static final Long SHOP_ID = 1L;

    private ShopLoadPort shopLoadPort;
    private ShopSavePort shopSavePort;
    private StorePriceVerificationAdapter adapter;
    private Shop shop;

    @BeforeEach
    void setUp() {
        shopLoadPort = mock(ShopLoadPort.class);
        shopSavePort = mock(ShopSavePort.class);
        adapter = new StorePriceVerificationAdapter(shopLoadPort, shopSavePort);
        shop = Shop.reconstitute(
            SHOP_ID, null, null, "맛있는 분식",
            BigDecimal.valueOf(37.497942), BigDecimal.valueOf(127.027621), 4.5,
            "서울시 송파구 위례성대로 10", "서울시 송파구 방이동 44-1", "02-1234-5678",
            null, null, false, false, false, 10000, false, false, false, null, null
        );
    }

    @Test
    @DisplayName("매장가 인증과 해제는 가게를 잠금 조회로 읽고 저장한다")
    void verifyAndClear_loadShopWithLock() {
        when(shopLoadPort.loadByIdForUpdate(ShopId.of(SHOP_ID))).thenReturn(shop);

        adapter.verifyStorePrice(SHOP_ID);
        assertThat(shop.isStorePriceVerified()).isTrue();
        adapter.clearStorePriceVerification(SHOP_ID);
        assertThat(shop.isStorePriceVerified()).isFalse();

        verify(shopLoadPort, never()).findById(any());
        verify(shopLoadPort, never()).loadById(any());
    }

    @Test
    @DisplayName("인증 여부 조회는 손님 화면에서도 쓰므로 가게를 잠그지 않는다")
    void isStorePriceVerified_doesNotLockShop() {
        when(shopLoadPort.loadById(ShopId.of(SHOP_ID))).thenReturn(shop);

        assertThat(adapter.isStorePriceVerified(SHOP_ID)).isFalse();

        verify(shopLoadPort, never()).findByIdForUpdate(any());
        verify(shopLoadPort, never()).loadByIdForUpdate(any());
        verify(shopSavePort, never()).save(any());
    }
}
