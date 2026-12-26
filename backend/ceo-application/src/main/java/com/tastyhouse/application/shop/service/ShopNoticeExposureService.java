package com.tastyhouse.application.shop.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.shop.model.ShopNotice;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shop.port.out.write.ShopNoticeLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopNoticeSavePort;

@Service
class ShopNoticeExposureService {

    private final ShopNoticeLoadPort shopNoticeLoadPort;
    private final ShopNoticeSavePort shopNoticeSavePort;

    public ShopNoticeExposureService(ShopNoticeLoadPort shopNoticeLoadPort, ShopNoticeSavePort shopNoticeSavePort) {
        this.shopNoticeLoadPort = shopNoticeLoadPort;
        this.shopNoticeSavePort = shopNoticeSavePort;
    }

    public void expose(ShopId shopId, ShopNotice target) {
        if (target.getId() == null) {
            throw new IllegalArgumentException("영속되지 않은 공지는 노출할 수 없습니다.");
        }

        List<Long> otherExposedIds = shopNoticeLoadPort.findExposedIdsByShopId(shopId).stream()
            .filter(id -> !id.equals(target.getId()))
            .toList();
        for (ShopNotice current : shopNoticeLoadPort.findAllByIdInForUpdate(otherExposedIds)) {
            current.unexpose();
            shopNoticeSavePort.save(current);
        }
        target.expose();
        shopNoticeSavePort.save(target);
    }

    public void unexpose(ShopNotice target) {
        target.unexpose();
        shopNoticeSavePort.save(target);
    }
}
