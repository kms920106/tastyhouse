package com.tastyhouse.application.product.service;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.in.ProductPriceItemCommand;
import com.tastyhouse.application.product.port.in.ProductPriceReplaceCommand;
import com.tastyhouse.application.shop.service.ShopOwnershipValidator;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class ProductPriceReplaceServiceTest {

    private static final Long CEO_ID = 7L;
    private static final Long SHOP_ID = 12L;
    private static final Long PRODUCT_ID = 30L;

    @Test
    @DisplayName("가격 교체는 가게를 잠그는 소유권 검사를 먼저 한 뒤 가격을 바꾼다")
    void replacePrices_locksShopBeforeReplacing() {
        ProductPriceService productPriceService = mock(ProductPriceService.class);
        ShopOwnershipValidator shopOwnershipValidator = mock(ShopOwnershipValidator.class);
        ProductPriceReplaceService service = new ProductPriceReplaceService(productPriceService, shopOwnershipValidator);

        service.replacePrices(new ProductPriceReplaceCommand(
            CEO_ID, SHOP_ID, PRODUCT_ID, List.of(new ProductPriceItemCommand(null, "기본", 12_000, null, null, 0))));

        InOrder order = inOrder(shopOwnershipValidator, productPriceService);
        order.verify(shopOwnershipValidator).validateOwnershipForUpdate(CEO_ID, SHOP_ID);
        order.verify(productPriceService)
            .replacePrices(eq(ShopId.of(SHOP_ID)), eq(ProductId.of(PRODUCT_ID)), any(), any());
        verifyNoMoreInteractions(shopOwnershipValidator);
    }
}
