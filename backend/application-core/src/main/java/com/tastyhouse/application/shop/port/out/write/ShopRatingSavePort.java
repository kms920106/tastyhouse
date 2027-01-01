package com.tastyhouse.application.shop.port.out.write;

import com.tastyhouse.domain.shop.vo.ShopId;

public interface ShopRatingSavePort {

    void syncRating(ShopId shopId);

    void syncAllRatings();
}
