package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopPhoneNumber;
import com.tastyhouse.domain.shop.vo.ShopId;

public interface ShopPhoneNumberLoadPort {

    List<ShopPhoneNumber> findByShopId(Long shopId);

    Optional<ShopId> findShopIdById(Long id);

    List<ShopPhoneNumber> findAllByShopIdForUpdate(ShopId shopId);
}
