package com.tastyhouse.application.product.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.product.model.StorePriceVerification;
import com.tastyhouse.domain.product.model.StorePriceVerificationItem;
import com.tastyhouse.domain.product.model.StorePriceVerificationStatus;
import com.tastyhouse.domain.product.vo.StorePriceVerificationId;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface StorePriceVerificationLoadPort {

    Optional<StorePriceVerification> findById(StorePriceVerificationId id);

    Optional<StorePriceVerification> findByIdForUpdate(StorePriceVerificationId id);

    default StorePriceVerification loadByIdForUpdate(StorePriceVerificationId id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_STORE_PRICE_VERIFICATION_NOT_FOUND));
    }

    boolean existsByShopIdAndStatusIn(ShopId shopId, List<StorePriceVerificationStatus> statuses);

    List<StorePriceVerificationItem> findAllItemsByVerificationId(StorePriceVerificationId verificationId);
}
