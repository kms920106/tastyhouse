package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.tastyhouse.domain.region.vo.AdminDongId;
import com.tastyhouse.domain.shop.model.DeliveryAreaSource;
import com.tastyhouse.domain.shop.model.ShopDeliveryArea;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

public interface ShopDeliveryAreaLoadPort {

    List<ShopDeliveryArea> findByShopId(ShopId shopId);

    Optional<ShopDeliveryArea> findById(Long deliveryAreaId);

    default ShopDeliveryArea loadById(Long deliveryAreaId) {
        return findById(deliveryAreaId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_DELIVERY_AREA_NOT_FOUND));
    }

    boolean existsByShopIdAndAdminDongId(ShopId shopId, AdminDongId adminDongId);

    long countByShopId(ShopId shopId);

    List<ShopDeliveryArea> findByShopIdAndSource(ShopId shopId, DeliveryAreaSource source);

    Set<AdminDongId> findAdminDongIdsByShopId(ShopId shopId);
}
