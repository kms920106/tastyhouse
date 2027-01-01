package com.tastyhouse.application.product.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductPrice;
import com.tastyhouse.domain.product.model.StorePriceVerification;
import com.tastyhouse.domain.product.model.StorePriceVerificationItem;
import com.tastyhouse.domain.product.model.StorePriceVerificationStatus;
import com.tastyhouse.domain.product.vo.ProductDiscountInfo;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductPriceId;
import com.tastyhouse.domain.product.vo.StorePriceVerificationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.ShopRequestIndexSyncPort;
import com.tastyhouse.application.product.port.out.StorePriceVerificationPort;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceSavePort;
import com.tastyhouse.application.product.port.out.write.StorePriceVerificationLoadPort;
import com.tastyhouse.application.product.port.out.write.StorePriceVerificationSavePort;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StorePriceVerificationServiceTest {

    private static final StorePriceVerificationId VERIFICATION_ID = StorePriceVerificationId.of(1L);
    private static final ProductId PRODUCT_ID = ProductId.of(10L);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 24, 12, 0);

    @Test
    @DisplayName("승인은 신청 항목 순서와 관계없이 가격을 id 오름차순으로 잠근다")
    void approve_locksPricesInIdOrder() {
        StorePriceVerificationLoadPort verificationLoadPort = mock(StorePriceVerificationLoadPort.class);
        ProductPriceLoadPort productPriceLoadPort = mock(ProductPriceLoadPort.class);
        when(verificationLoadPort.findByIdForUpdate(VERIFICATION_ID)).thenReturn(Optional.of(inProgressVerification()));
        when(verificationLoadPort.findAllItemsByVerificationId(VERIFICATION_ID))
            .thenReturn(List.of(item(1L, 30L), item(2L, 10L), item(3L, 20L)));
        when(productPriceLoadPort.findByIdForUpdate(any()))
            .thenAnswer(invocation -> Optional.of(price(invocation.getArgument(0))));
        StorePriceVerificationService service = new StorePriceVerificationService(
            verificationLoadPort,
            mock(StorePriceVerificationSavePort.class),
            productPriceLoadPort,
            mock(ProductPriceSavePort.class),
            mock(ProductLoadPort.class),
            mock(StorePriceVerificationPort.class),
            mock(ShopRequestIndexSyncPort.class)
        );

        service.approve(VERIFICATION_ID, NOW);

        InOrder lockOrder = inOrder(productPriceLoadPort);
        lockOrder.verify(productPriceLoadPort).findByIdForUpdate(ProductPriceId.of(10L));
        lockOrder.verify(productPriceLoadPort).findByIdForUpdate(ProductPriceId.of(20L));
        lockOrder.verify(productPriceLoadPort).findByIdForUpdate(ProductPriceId.of(30L));
        verify(productPriceLoadPort, never()).findById(any());
    }

    @Test
    @DisplayName("승인은 신청 → 가게 인증 → 가격 순으로 잠그고 저장한다")
    void approve_locksVerificationThenShopThenPrices() {
        StorePriceVerificationLoadPort verificationLoadPort = mock(StorePriceVerificationLoadPort.class);
        ProductPriceLoadPort productPriceLoadPort = mock(ProductPriceLoadPort.class);
        ProductPriceSavePort productPriceSavePort = mock(ProductPriceSavePort.class);
        StorePriceVerificationPort storePriceVerificationPort = mock(StorePriceVerificationPort.class);
        when(verificationLoadPort.findByIdForUpdate(VERIFICATION_ID)).thenReturn(Optional.of(inProgressVerification()));
        when(verificationLoadPort.findAllItemsByVerificationId(VERIFICATION_ID)).thenReturn(List.of(item(1L, 10L)));
        when(productPriceLoadPort.findByIdForUpdate(any()))
            .thenAnswer(invocation -> Optional.of(price(invocation.getArgument(0))));
        StorePriceVerificationService service = new StorePriceVerificationService(
            verificationLoadPort,
            mock(StorePriceVerificationSavePort.class),
            productPriceLoadPort,
            productPriceSavePort,
            mock(ProductLoadPort.class),
            storePriceVerificationPort,
            mock(ShopRequestIndexSyncPort.class)
        );

        service.approve(VERIFICATION_ID, NOW);

        InOrder lockOrder = inOrder(
            verificationLoadPort, storePriceVerificationPort, productPriceLoadPort, productPriceSavePort);
        lockOrder.verify(verificationLoadPort).findByIdForUpdate(VERIFICATION_ID);
        lockOrder.verify(storePriceVerificationPort).verifyStorePrice(1L);
        lockOrder.verify(productPriceLoadPort).findByIdForUpdate(ProductPriceId.of(10L));
        lockOrder.verify(productPriceSavePort).save(any());
    }

    @Test
    @DisplayName("승인은 가게 인증 뒤 상품을 id 오름차순으로 중복 없이 잠그고 나서 가격을 잠근다")
    void approve_locksProductsInIdOrderBeforePrices() {
        StorePriceVerificationLoadPort verificationLoadPort = mock(StorePriceVerificationLoadPort.class);
        ProductPriceLoadPort productPriceLoadPort = mock(ProductPriceLoadPort.class);
        ProductLoadPort productLoadPort = mock(ProductLoadPort.class);
        StorePriceVerificationPort storePriceVerificationPort = mock(StorePriceVerificationPort.class);
        ProductId largerProductId = ProductId.of(20L);
        when(verificationLoadPort.findByIdForUpdate(VERIFICATION_ID)).thenReturn(Optional.of(inProgressVerification()));
        when(verificationLoadPort.findAllItemsByVerificationId(VERIFICATION_ID)).thenReturn(List.of(
            item(1L, largerProductId, 10L, false), item(2L, PRODUCT_ID, 20L, false), item(3L, PRODUCT_ID, 30L, false)));
        when(productPriceLoadPort.findByIdForUpdate(any()))
            .thenAnswer(invocation -> Optional.of(price(invocation.getArgument(0))));
        StorePriceVerificationService service = new StorePriceVerificationService(
            verificationLoadPort,
            mock(StorePriceVerificationSavePort.class),
            productPriceLoadPort,
            mock(ProductPriceSavePort.class),
            productLoadPort,
            storePriceVerificationPort,
            mock(ShopRequestIndexSyncPort.class)
        );

        service.approve(VERIFICATION_ID, NOW);

        InOrder lockOrder = inOrder(storePriceVerificationPort, productLoadPort, productPriceLoadPort);
        lockOrder.verify(storePriceVerificationPort).verifyStorePrice(1L);
        lockOrder.verify(productLoadPort).findActiveByIdForUpdate(PRODUCT_ID);
        lockOrder.verify(productLoadPort).findActiveByIdForUpdate(largerProductId);
        lockOrder.verify(productPriceLoadPort).findByIdForUpdate(ProductPriceId.of(10L));
        verify(productLoadPort, times(2)).findActiveByIdForUpdate(any());
    }

    @Test
    @DisplayName("승인으로 픽업가가 할인가보다 싸지면 거부하고 가격과 신청을 저장하지 않는다")
    void approve_rejectsPickupPriceBelowDiscount() {
        StorePriceVerificationLoadPort verificationLoadPort = mock(StorePriceVerificationLoadPort.class);
        StorePriceVerificationSavePort verificationSavePort = mock(StorePriceVerificationSavePort.class);
        ProductPriceLoadPort productPriceLoadPort = mock(ProductPriceLoadPort.class);
        ProductPriceSavePort productPriceSavePort = mock(ProductPriceSavePort.class);
        ProductLoadPort productLoadPort = mock(ProductLoadPort.class);
        when(verificationLoadPort.findByIdForUpdate(VERIFICATION_ID)).thenReturn(Optional.of(inProgressVerification()));
        when(verificationLoadPort.findAllItemsByVerificationId(VERIFICATION_ID))
            .thenReturn(List.of(item(1L, PRODUCT_ID, 10L, true)));
        when(productPriceLoadPort.findByIdForUpdate(any()))
            .thenAnswer(invocation -> Optional.of(price(invocation.getArgument(0))));
        when(productLoadPort.findActiveByIdForUpdate(PRODUCT_ID)).thenReturn(Optional.of(discountedProduct(9_500)));
        StorePriceVerificationService service = new StorePriceVerificationService(
            verificationLoadPort,
            verificationSavePort,
            productPriceLoadPort,
            productPriceSavePort,
            productLoadPort,
            mock(StorePriceVerificationPort.class),
            mock(ShopRequestIndexSyncPort.class)
        );

        assertThatThrownBy(() -> service.approve(VERIFICATION_ID, NOW))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(DomainErrorCode.PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE);

        verify(productPriceSavePort, never()).save(any());
        verify(verificationSavePort, never()).save(any());
    }

    private static Product discountedProduct(int discountPrice) {
        return Product.reconstitute(
            PRODUCT_ID.value(), ShopId.of(1L), null, "떡볶이", null,
            10_000, ProductDiscountInfo.of(discountPrice, null), null, 0, false, null, false, null, true, 0, false,
            false, null, false, null, null, null, null, null, null
        );
    }

    private static StorePriceVerification inProgressVerification() {
        return StorePriceVerification.reconstitute(
            1L, ShopId.of(1L), UploadedFileId.of(5L), StorePriceVerificationStatus.IN_PROGRESS, null, 7L, null, NOW, NOW);
    }

    private static StorePriceVerificationItem item(long itemId, long priceId) {
        return item(itemId, PRODUCT_ID, priceId, false);
    }

    private static StorePriceVerificationItem item(
        long itemId,
        ProductId productId,
        long priceId,
        boolean applyPickupSamePrice
    ) {
        return StorePriceVerificationItem.reconstitute(
            itemId, VERIFICATION_ID, productId, ProductPriceId.of(priceId), 9_000, applyPickupSamePrice, NOW, NOW);
    }

    private static ProductPrice price(ProductPriceId priceId) {
        return ProductPrice.reconstitute(
            priceId.value(), PRODUCT_ID, "보통", 10_000, null, null, 0, null, NOW, NOW);
    }
}
