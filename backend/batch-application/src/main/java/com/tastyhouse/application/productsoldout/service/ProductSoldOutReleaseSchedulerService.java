package com.tastyhouse.application.productsoldout.service;

import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductCommonOption;
import com.tastyhouse.domain.product.model.ProductOption;
import com.tastyhouse.domain.product.vo.ProductCommonOptionId;
import com.tastyhouse.application.product.port.out.write.ProductCommonOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionLoadPort;
import com.tastyhouse.application.productsoldout.port.in.ReleaseExpiredSoldOutUseCase;

@Service
class ProductSoldOutReleaseSchedulerService implements ReleaseExpiredSoldOutUseCase {

    private static final Logger log = LoggerFactory.getLogger(ProductSoldOutReleaseSchedulerService.class);

    private final ProductLoadPort productLoadPort;
    private final ProductOptionLoadPort productOptionLoadPort;
    private final ProductCommonOptionLoadPort productCommonOptionLoadPort;
    private final ProductSoldOutReleaseExecutor productSoldOutReleaseExecutor;

    public ProductSoldOutReleaseSchedulerService(
        ProductLoadPort productLoadPort,
        ProductOptionLoadPort productOptionLoadPort,
        ProductCommonOptionLoadPort productCommonOptionLoadPort,
        ProductSoldOutReleaseExecutor productSoldOutReleaseExecutor
    ) {
        this.productLoadPort = productLoadPort;
        this.productOptionLoadPort = productOptionLoadPort;
        this.productCommonOptionLoadPort = productCommonOptionLoadPort;
        this.productSoldOutReleaseExecutor = productSoldOutReleaseExecutor;
    }

    @Override
    public void releaseExpiredSoldOut() {
        LocalDateTime now = LocalDateTime.now();

        List<Product> products = productLoadPort.findAllActiveSoldOutExpiredBefore(now);
        List<ProductOption> options = productOptionLoadPort.findAllSoldOutExpiredBefore(now);
        List<ProductCommonOption> commonOptions = productCommonOptionLoadPort.findAllSoldOutExpiredBefore(now);

        int total = products.size() + options.size() + commonOptions.size();
        if (total == 0) {
            log.info("품절 자동해제 대상 없음: now={}", now);
            return;
        }

        int succeeded = 0;
        int skipped = 0;
        int failed = 0;

        for (Product product : products) {
            try {
                if (productSoldOutReleaseExecutor.releaseProduct(product.getProductId(), now) == SoldOutReleaseOutcome.RELEASED) {
                    succeeded++;
                } else {
                    skipped++;
                }
            } catch (Exception e) {
                log.error("메뉴 품절 자동해제 실패: productId={}, soldOutUntil={}",
                    product.getId(), product.getSoldOutUntil(), e);
                failed++;
            }
        }
        for (ProductOption option : options) {
            try {
                if (productSoldOutReleaseExecutor.releaseOption(option.getProductOptionId(), now) == SoldOutReleaseOutcome.RELEASED) {
                    succeeded++;
                } else {
                    skipped++;
                }
            } catch (Exception e) {
                log.error("옵션 품절 자동해제 실패: optionId={}, soldOutUntil={}",
                    option.getId(), option.getSoldOutUntil(), e);
                failed++;
            }
        }
        for (ProductCommonOption option : commonOptions) {
            try {
                if (productSoldOutReleaseExecutor.releaseCommonOption(ProductCommonOptionId.of(option.getId()), now) == SoldOutReleaseOutcome.RELEASED) {
                    succeeded++;
                } else {
                    skipped++;
                }
            } catch (Exception e) {
                log.error("공통 옵션 품절 자동해제 실패: commonOptionId={}, soldOutUntil={}",
                    option.getId(), option.getSoldOutUntil(), e);
                failed++;
            }
        }

        log.info("품절 자동해제 완료: now={}, 메뉴 {} 건, 옵션 {} 건, 공통옵션 {} 건, 성공 {} 건, 건너뜀 {} 건, 실패 {} 건",
            now, products.size(), options.size(), commonOptions.size(), succeeded, skipped, failed);
    }
}
