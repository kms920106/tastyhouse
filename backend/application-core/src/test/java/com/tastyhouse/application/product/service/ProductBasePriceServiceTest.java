package com.tastyhouse.application.product.service;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductPrice;
import com.tastyhouse.domain.product.vo.ProductCategoryId;
import com.tastyhouse.domain.product.vo.ProductDiscountInfo;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.StorePriceVerificationPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceSavePort;
import com.tastyhouse.application.product.port.out.write.ProductSavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ProductBasePriceServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);
    private static final ProductId PRODUCT_ID = ProductId.of(10L);
    private static final LocalDateTime PICKUP_SET_AT = LocalDateTime.of(2026, 12, 1, 12, 0);

    private final ProductPriceLoadPort priceLoadPort = mock(ProductPriceLoadPort.class);
    private final ProductPriceSavePort priceSavePort = mock(ProductPriceSavePort.class);
    private final ProductSavePort productSavePort = mock(ProductSavePort.class);
    private final StorePriceVerificationPort verificationPort = mock(StorePriceVerificationPort.class);
    private final ProductBasePriceService service =
        new ProductBasePriceService(priceLoadPort, priceSavePort, productSavePort, verificationPort);

    @Test
    @DisplayName("가격 행이 없으면 새 정가로 기본 가격 행을 추가한다")
    void changeBasePrice_addsRowWhenMissing() {
        Product product = product(10000, null);
        when(priceLoadPort.findAllByProductIdForUpdate(PRODUCT_ID)).thenReturn(List.of());

        service.changeBasePrice(product, 12000, null, null);

        ArgumentCaptor<ProductPrice> saved = ArgumentCaptor.forClass(ProductPrice.class);
        verify(priceSavePort).save(saved.capture());
        assertThat(saved.getValue().getId()).isNull();
        assertThat(saved.getValue().getDeliveryPrice()).isEqualTo(12000);
        assertThat(saved.getValue().getSort()).isZero();
        assertThat(product.getOriginalPrice()).isEqualTo(12000);
        verify(productSavePort).save(product);
    }

    @Test
    @DisplayName("잠금 조회로 읽은 가격 행 중 sort, id가 가장 작은 행의 배달가만 바꾼다")
    void changeBasePrice_changesOnlyBaseRow() {
        Product product = product(10000, null);
        ProductPrice larger = price(501L, "곱빼기", 13000, null, null, 1);
        ProductPrice tied = price(502L, "특", 11000, null, null, 0);
        ProductPrice base = price(500L, "보통", 10000, 15000, 9000, 0);
        when(priceLoadPort.findAllByProductIdForUpdate(PRODUCT_ID)).thenReturn(List.of(larger, tied, base));

        service.changeBasePrice(product, 12000, null, null);

        verify(priceSavePort).save(base);
        verify(priceSavePort, never()).save(larger);
        verify(priceSavePort, never()).save(tied);
        verify(priceLoadPort, never()).findAllByProductId(any());
        assertThat(base.getDeliveryPrice()).isEqualTo(12000);
        assertThat(base.getPriceName()).isEqualTo("보통");
        assertThat(base.getStorePrice()).isEqualTo(15000);
        assertThat(base.getPickupPrice()).isEqualTo(9000);
        assertThat(base.getPickupPriceSetAt()).isEqualTo(PICKUP_SET_AT);
    }

    @Test
    @DisplayName("정가와 할인가를 동시에 내리거나 올릴 수 있다")
    void changeBasePrice_allowsSimultaneousChange() {
        Product lowered = product(10000, 9000);
        Product raised = product(10000, 9500);
        when(priceLoadPort.findAllByProductIdForUpdate(PRODUCT_ID))
            .thenReturn(List.of(price(500L, null, 10000, null, null, 0)))
            .thenReturn(List.of(price(500L, null, 10000, null, null, 0)));

        service.changeBasePrice(lowered, 8000, 7000, null);
        service.changeBasePrice(raised, 12000, 11000, null);

        assertThat(lowered.getOriginalPrice()).isEqualTo(8000);
        assertThat(lowered.getDiscountPrice()).isEqualTo(7000);
        assertThat(raised.getOriginalPrice()).isEqualTo(12000);
        assertThat(raised.getDiscountPrice()).isEqualTo(11000);
    }

    @Test
    @DisplayName("할인가가 새 정가보다 크면 거부하고 아무것도 저장하지 않는다")
    void changeBasePrice_rejectsDiscountAboveOriginal() {
        Product product = product(10000, null);

        assertThatThrownBy(() -> service.changeBasePrice(product, 8000, 9000, null))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.PRODUCT_DISCOUNT_PRICE_EXCEEDS_ORIGINAL);

        verify(priceSavePort, never()).save(any());
        verify(productSavePort, never()).save(any());
    }

    @Test
    @DisplayName("기본이 아닌 가격 행이 할인가보다 싸면 거부하고 상품을 저장하지 않으며 인증도 재점검하지 않는다")
    void changeBasePrice_rejectsDiscountAboveOtherRow() {
        Product product = product(10000, null);
        when(priceLoadPort.findAllByProductIdForUpdate(PRODUCT_ID)).thenReturn(List.of(
            price(500L, "보통", 10000, null, null, 0),
            price(501L, "소", 7000, null, null, 1)));

        assertThatThrownBy(() -> service.changeBasePrice(product, 12000, 8000, null))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE);

        verify(productSavePort, never()).save(any());
        verify(verificationPort, never()).isStorePriceVerified(anyLong());
    }

    @Test
    @DisplayName("새 배달가가 매장가를 넘으면 그 행의 매장가·픽업가를 비우고 가게 인증을 해제한다")
    void changeBasePrice_clearsVerificationWhenAboveStorePrice() {
        Product product = product(10000, null);
        ProductPrice base = price(500L, null, 10000, 11000, 9000, 0);
        when(priceLoadPort.findAllByProductIdForUpdate(PRODUCT_ID)).thenReturn(List.of(base));
        when(priceLoadPort.findAllOfActiveProductsByShopIdForUpdate(SHOP_ID)).thenReturn(List.of(base));
        when(verificationPort.isStorePriceVerified(SHOP_ID.value())).thenReturn(true);

        service.changeBasePrice(product, 12000, null, null);

        assertThat(base.getStorePrice()).isNull();
        assertThat(base.getPickupPrice()).isNull();
        verify(verificationPort).clearStorePriceVerification(SHOP_ID.value());
    }

    @Test
    @DisplayName("정가가 그대로면 가격 행을 저장하지 않고 가게 전체 가격도 잠그지 않는다")
    void changeBasePrice_skipsPriceRowsWhenUnchanged() {
        Product product = product(10000, null);
        when(priceLoadPort.findAllByProductIdForUpdate(PRODUCT_ID))
            .thenReturn(List.of(price(500L, null, 10000, 11000, null, 0)));

        service.changeBasePrice(product, 10000, 9000, null);

        assertThat(product.getDiscountPrice()).isEqualTo(9000);
        verify(productSavePort).save(product);
        verify(priceSavePort, never()).save(any());
        verify(priceLoadPort, never()).findAllOfActiveProductsByShopIdForUpdate(any());
        verify(verificationPort, never()).isStorePriceVerified(anyLong());
    }

    private static Product product(Integer originalPrice, Integer discountPrice) {
        return Product.reconstitute(
            PRODUCT_ID.value(), SHOP_ID, ProductCategoryId.of(2L), "떡볶이", null,
            originalPrice, ProductDiscountInfo.of(discountPrice, null), null, 0, false, null, false, null, true, 0, false,
            false, null, false, null, null, null, null, null, null
        );
    }

    private static ProductPrice price(
        Long id,
        String name,
        Integer deliveryPrice,
        Integer storePrice,
        Integer pickupPrice,
        Integer sort
    ) {
        return ProductPrice.reconstitute(
            id, PRODUCT_ID, name, deliveryPrice, storePrice, pickupPrice, sort,
            pickupPrice == null ? null : PICKUP_SET_AT, null, null);
    }
}
