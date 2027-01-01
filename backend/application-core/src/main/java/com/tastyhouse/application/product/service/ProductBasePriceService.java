package com.tastyhouse.application.product.service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductPrice;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.StorePriceVerificationPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceSavePort;
import com.tastyhouse.application.product.port.out.write.ProductSavePort;

@Service
class ProductBasePriceService {

    private static final int BASE_PRICE_SORT = 0;

    private static final Comparator<ProductPrice> BASE_PRICE_ORDER = Comparator
        .comparing(ProductPrice::getSort, Comparator.nullsFirst(Comparator.<Integer>naturalOrder()))
        .thenComparing(ProductPrice::getId);

    private final ProductPriceLoadPort productPriceLoadPort;
    private final ProductPriceSavePort productPriceSavePort;
    private final ProductSavePort productSavePort;
    private final StorePriceVerificationPort storePriceVerificationPort;

    public ProductBasePriceService(
        ProductPriceLoadPort productPriceLoadPort,
        ProductPriceSavePort productPriceSavePort,
        ProductSavePort productSavePort,
        StorePriceVerificationPort storePriceVerificationPort
    ) {
        this.productPriceLoadPort = productPriceLoadPort;
        this.productPriceSavePort = productPriceSavePort;
        this.productSavePort = productSavePort;
        this.storePriceVerificationPort = storePriceVerificationPort;
    }

    public void registerInitialPrice(ProductId productId, Integer deliveryPrice) {
        productPriceSavePort.save(
            ProductPrice.of(productId, null, deliveryPrice, null, null, BASE_PRICE_SORT, null));
    }

    public void changeBasePrice(Product product, Integer originalPrice, Integer discountPrice, BigDecimal discountRate) {
        product.syncPrices(originalPrice, discountPrice, discountRate);

        List<ProductPrice> prices = productPriceLoadPort.findAllByProductIdForUpdate(product.getProductId());
        boolean deliveryPriceChanged = findBasePrice(prices)
            .map(basePrice -> changeDeliveryPrice(basePrice, originalPrice))
            .orElseGet(() -> {
                registerInitialPrice(product.getProductId(), originalPrice);
                return false;
            });
        product.requireDiscountWithin(prices);
        productSavePort.save(product);

        if (deliveryPriceChanged) {
            refreshStorePriceVerification(product.getShopId());
        }
    }

    public void syncOriginalPrice(Product product, List<ProductPrice> saved) {
        Integer basePrice = findBasePrice(saved).map(ProductPrice::getDeliveryPrice).orElse(null);
        if (basePrice == null) {
            return;
        }
        product.syncOriginalPrice(basePrice);
        productSavePort.save(product);
    }

    public void refreshStorePriceVerification(ShopId shopId) {
        if (!storePriceVerificationPort.isStorePriceVerified(shopId.value())) {
            return;
        }
        List<ProductPrice> violated = productPriceLoadPort.findAllOfActiveProductsByShopIdForUpdate(shopId).stream()
            .filter(ProductPrice::isDeliveryPriceHigherThanStorePrice)
            .toList();
        if (violated.isEmpty()) {
            return;
        }

        for (ProductPrice price : violated) {
            price.clearStoreAndPickupPrice();
            productPriceSavePort.save(price);
        }
        storePriceVerificationPort.clearStorePriceVerification(shopId.value());
    }

    private boolean changeDeliveryPrice(ProductPrice basePrice, Integer deliveryPrice) {
        if (deliveryPrice.equals(basePrice.getDeliveryPrice())) {
            return false;
        }
        basePrice.change(
            basePrice.getPriceName(),
            deliveryPrice,
            basePrice.getStorePrice(),
            basePrice.getPickupPrice(),
            basePrice.getSort(),
            LocalDateTime.now()
        );
        productPriceSavePort.save(basePrice);
        return true;
    }

    private static Optional<ProductPrice> findBasePrice(List<ProductPrice> prices) {
        return prices.stream().min(BASE_PRICE_ORDER);
    }
}
