package com.tastyhouse.application.productsoldout.service;

import java.time.LocalDateTime;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductCommonOption;
import com.tastyhouse.domain.product.model.ProductOption;
import com.tastyhouse.domain.product.vo.ProductCommonOptionId;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductOptionId;
import com.tastyhouse.application.product.port.out.write.ProductCommonOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductCommonOptionSavePort;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionSavePort;
import com.tastyhouse.application.product.port.out.write.ProductSavePort;

@Component
class ProductSoldOutReleaseExecutor {

    private final ProductLoadPort productLoadPort;
    private final ProductSavePort productSavePort;
    private final ProductOptionLoadPort productOptionLoadPort;
    private final ProductOptionSavePort productOptionSavePort;
    private final ProductCommonOptionLoadPort productCommonOptionLoadPort;
    private final ProductCommonOptionSavePort productCommonOptionSavePort;

    public ProductSoldOutReleaseExecutor(
        ProductLoadPort productLoadPort,
        ProductSavePort productSavePort,
        ProductOptionLoadPort productOptionLoadPort,
        ProductOptionSavePort productOptionSavePort,
        ProductCommonOptionLoadPort productCommonOptionLoadPort,
        ProductCommonOptionSavePort productCommonOptionSavePort
    ) {
        this.productLoadPort = productLoadPort;
        this.productSavePort = productSavePort;
        this.productOptionLoadPort = productOptionLoadPort;
        this.productOptionSavePort = productOptionSavePort;
        this.productCommonOptionLoadPort = productCommonOptionLoadPort;
        this.productCommonOptionSavePort = productCommonOptionSavePort;
    }

    @Transactional
    public SoldOutReleaseOutcome releaseProduct(ProductId productId, LocalDateTime now) {
        Product product = productLoadPort.findActiveByIdForUpdate(productId).orElse(null);
        if (product == null || !product.isSoldOutExpired(now)) {
            return SoldOutReleaseOutcome.SKIPPED;
        }
        product.releaseSoldOut();
        productSavePort.save(product);
        return SoldOutReleaseOutcome.RELEASED;
    }

    @Transactional
    public SoldOutReleaseOutcome releaseOption(ProductOptionId optionId, LocalDateTime now) {
        ProductOption option = productOptionLoadPort.findByIdForUpdate(optionId).orElse(null);
        if (option == null || !option.isSoldOutExpired(now)) {
            return SoldOutReleaseOutcome.SKIPPED;
        }
        option.releaseSoldOut();
        productOptionSavePort.save(option);
        return SoldOutReleaseOutcome.RELEASED;
    }

    @Transactional
    public SoldOutReleaseOutcome releaseCommonOption(ProductCommonOptionId commonOptionId, LocalDateTime now) {
        ProductCommonOption commonOption = productCommonOptionLoadPort.findByIdForUpdate(commonOptionId).orElse(null);
        if (commonOption == null || !commonOption.isSoldOutExpired(now)) {
            return SoldOutReleaseOutcome.SKIPPED;
        }
        commonOption.releaseSoldOut();
        productCommonOptionSavePort.save(commonOption);
        return SoldOutReleaseOutcome.RELEASED;
    }
}
