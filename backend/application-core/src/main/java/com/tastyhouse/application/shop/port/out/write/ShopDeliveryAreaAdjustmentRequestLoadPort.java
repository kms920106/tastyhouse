package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.DeliveryAreaAdjustmentStatus;
import com.tastyhouse.domain.shop.model.ShopDeliveryAreaAdjustmentRequest;
import com.tastyhouse.domain.shop.vo.ShopId;

public interface ShopDeliveryAreaAdjustmentRequestLoadPort {

    Optional<ShopDeliveryAreaAdjustmentRequest> findById(Long id);

    Optional<ShopDeliveryAreaAdjustmentRequest> findByIdForUpdate(Long id);

    boolean existsByShopIdAndStatusIn(ShopId shopId, List<DeliveryAreaAdjustmentStatus> statuses);
}
