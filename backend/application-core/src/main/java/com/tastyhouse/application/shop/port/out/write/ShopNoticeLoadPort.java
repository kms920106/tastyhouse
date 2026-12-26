package com.tastyhouse.application.shop.port.out.write;

import java.util.List;
import java.util.Optional;

import com.tastyhouse.domain.shop.model.ShopNotice;
import com.tastyhouse.domain.shop.vo.ShopId;

public interface ShopNoticeLoadPort {

    Optional<ShopNotice> findByIdForUpdate(Long id);

    List<Long> findExposedIdsByShopId(ShopId shopId);

    List<ShopNotice> findAllByIdInForUpdate(List<Long> ids);
}
