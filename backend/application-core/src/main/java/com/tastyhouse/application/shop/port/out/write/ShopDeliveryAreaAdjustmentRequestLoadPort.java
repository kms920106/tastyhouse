package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.DeliveryAreaAdjustmentStatus;
import com.tastyhouse.domain.shop.model.ShopDeliveryAreaAdjustmentRequest;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopDeliveryAreaAdjustmentRequestLoadPort {

    Optional<ShopDeliveryAreaAdjustmentRequest> findById(Long id);

    Optional<ShopDeliveryAreaAdjustmentRequest> findByIdForUpdate(Long id);

    default ShopDeliveryAreaAdjustmentRequest loadByIdForUpdate(Long id) {
        return findByIdForUpdate(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST_NOT_FOUND));
    }

    boolean existsByShopIdAndStatusIn(ShopId shopId, List<DeliveryAreaAdjustmentStatus> statuses);
}
