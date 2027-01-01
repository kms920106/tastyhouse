package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.ceo.vo.CeoId;
import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.model.ShopBookmark;
import com.tastyhouse.domain.shop.model.ShopChangeActionType;
import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopChangeType;
import com.tastyhouse.domain.shop.model.ShopChangeValueFormatter;
import com.tastyhouse.domain.shop.model.ShopOwnerMessageHistory;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.domain.shop.vo.StationId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.out.write.ShopBookmarkLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopBookmarkSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopOwnerMessageHistoryLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopOwnerMessageHistorySavePort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;
import com.tastyhouse.application.shop.port.out.write.StationLoadPort;

@Service
class ShopLifecycleService {

    private static final int SHOP_INTRODUCTION_MAX_LENGTH = 500;

    private final ShopLoadPort shopLoadPort;
    private final ShopSavePort shopSavePort;
    private final ShopOwnerMessageHistoryLoadPort shopOwnerMessageHistoryLoadPort;
    private final ShopOwnerMessageHistorySavePort shopOwnerMessageHistorySavePort;
    private final ShopBookmarkLoadPort shopBookmarkLoadPort;
    private final ShopBookmarkSavePort shopBookmarkSavePort;
    private final StationLoadPort stationLoadPort;
    private final ShopImageApprovalService shopImageApprovalService;
    private final ProhibitedWordValidator prohibitedWordValidator;
    private final ShopChangeHistoryRecorder shopChangeHistoryRecorder;
    private final ShopCeoAssignmentRecorder shopCeoAssignmentRecorder;
    private final ShopPhoneNumberService shopPhoneNumberService;

    public ShopLifecycleService(
        ShopLoadPort shopLoadPort,
        ShopSavePort shopSavePort,
        ShopOwnerMessageHistoryLoadPort shopOwnerMessageHistoryLoadPort,
        ShopOwnerMessageHistorySavePort shopOwnerMessageHistorySavePort,
        ShopBookmarkLoadPort shopBookmarkLoadPort,
        ShopBookmarkSavePort shopBookmarkSavePort,
        StationLoadPort stationLoadPort,
        ShopImageApprovalService shopImageApprovalService,
        ProhibitedWordValidator prohibitedWordValidator,
        ShopChangeHistoryRecorder shopChangeHistoryRecorder,
        ShopCeoAssignmentRecorder shopCeoAssignmentRecorder,
        ShopPhoneNumberService shopPhoneNumberService
    ) {
        this.shopLoadPort = shopLoadPort;
        this.shopSavePort = shopSavePort;
        this.shopOwnerMessageHistoryLoadPort = shopOwnerMessageHistoryLoadPort;
        this.shopOwnerMessageHistorySavePort = shopOwnerMessageHistorySavePort;
        this.shopBookmarkLoadPort = shopBookmarkLoadPort;
        this.shopBookmarkSavePort = shopBookmarkSavePort;
        this.stationLoadPort = stationLoadPort;
        this.shopImageApprovalService = shopImageApprovalService;
        this.prohibitedWordValidator = prohibitedWordValidator;
        this.shopChangeHistoryRecorder = shopChangeHistoryRecorder;
        this.shopCeoAssignmentRecorder = shopCeoAssignmentRecorder;
        this.shopPhoneNumberService = shopPhoneNumberService;
    }

    public Shop createShop(
        Long adminId,
        Long ceoId,
        Long stationId,
        String name,
        BigDecimal latitude,
        BigDecimal longitude,
        String roadAddress,
        String lotAddress,
        String phoneNumber,
        Long thumbnailImageFileId
    ) {
        validateStationExists(stationId);
        Shop shop = Shop.of(
            StationId.of(stationId),
            name,
            latitude,
            longitude,
            roadAddress,
            lotAddress,
            thumbnailImageFileId == null ? null : UploadedFileId.of(thumbnailImageFileId)
        );
        shop.assignCeo(ceoId == null ? null : CeoId.of(ceoId));
        Shop savedShop = shopSavePort.save(shop);

        if (ceoId != null) {
            shopCeoAssignmentRecorder.recordGrant(savedShop.getShopId(), CeoId.of(ceoId), adminId);
        }
        if (phoneNumber != null && !phoneNumber.isBlank()) {
            shopPhoneNumberService.addPhoneNumber(
                savedShop.getShopId(), phoneNumber.strip(), false, ShopChangeActor.admin(adminId)
            );
        }
        return savedShop;
    }

    public void updateShop(
        Long adminId,
        ShopId shopId,
        Long stationId,
        String name,
        BigDecimal latitude,
        BigDecimal longitude,
        String roadAddress,
        String lotAddress,
        String phoneNumber,
        Long thumbnailImageFileId
    ) {
        validateStationExists(stationId);
        Shop shop = shopLoadPort.findByIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));
        shop.update(
            StationId.of(stationId),
            name,
            latitude,
            longitude,
            roadAddress,
            lotAddress,
            thumbnailImageFileId == null ? null : UploadedFileId.of(thumbnailImageFileId)
        );
        shopSavePort.save(shop);
        shopPhoneNumberService.assignPrimaryNumber(shopId, phoneNumber, ShopChangeActor.admin(adminId));
    }

    public void closeShop(ShopId shopId) {
        Shop shop = shopLoadPort.findByIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));
        shop.close();
        shopSavePort.save(shop);
    }

    public void changeCupDepositEnabled(ShopId shopId, boolean cupDepositEnabled) {
        Shop shop = shopLoadPort.findByIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));
        shop.changeCupDepositEnabled(cupDepositEnabled);
        shopSavePort.save(shop);
    }

    public void updateHolidayClosure(ShopId shopId, boolean closedOnPublicHolidays, ShopChangeActor actor) {
        Shop shop = shopLoadPort.findByIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));
        String previousValue = describeHolidayClosure(shop.isClosedOnPublicHolidays());

        shop.updateHolidayClosure(closedOnPublicHolidays);
        shopSavePort.save(shop);

        shopChangeHistoryRecorder.record(
            shopId,
            ShopChangeType.HOLIDAY_CLOSURE,
            ShopChangeActionType.UPDATE,
            actor,
            previousValue,
            describeHolidayClosure(shop.isClosedOnPublicHolidays())
        );
    }

    public void changeVisibility(ShopId shopId, boolean hidden, ShopChangeActor actor) {
        if (shopImageApprovalService.existsPendingByShopId(shopId.value())) {
            throw new ApplicationException(ApplicationErrorCode.SHOP_STATUS_CHANGE_BLOCKED_BY_PENDING_REQUEST);
        }
        Shop shop = shopLoadPort.findByIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));
        String previousValue = describeVisibility(shop.isHidden());

        if (hidden) {
            shop.hide();
        } else {
            shop.show();
        }
        shopSavePort.save(shop);

        shopChangeHistoryRecorder.record(
            shopId,
            ShopChangeType.SHOP_VISIBILITY,
            ShopChangeActionType.UPDATE,
            actor,
            previousValue,
            describeVisibility(shop.isHidden())
        );
    }

    private String describeHolidayClosure(boolean closedOnPublicHolidays) {
        return closedOnPublicHolidays ? "공휴일 휴무" : "공휴일 정상영업";
    }

    private String describeVisibility(boolean hidden) {
        return hidden ? "노출정지" : "노출중";
    }

    public void createOwnerMessage(Long shopId, String message, ShopChangeActor actor) {
        if (message != null && message.length() > SHOP_INTRODUCTION_MAX_LENGTH) {
            throw new ApplicationException(ApplicationErrorCode.SHOP_INTRODUCTION_TOO_LONG);
        }
        prohibitedWordValidator.validate(message);

        String previousValue = describeIntroduction(
            shopOwnerMessageHistoryLoadPort.findLatestOwnerMessage(shopId)
                .map(ShopOwnerMessageHistory::getMessage)
                .orElse(null)
        );

        ShopOwnerMessageHistory ownerMessageHistory = ShopOwnerMessageHistory.of(ShopId.of(shopId), message);
        shopOwnerMessageHistorySavePort.saveOwnerMessage(ownerMessageHistory);

        shopChangeHistoryRecorder.record(
            ShopId.of(shopId),
            ShopChangeType.INTRODUCTION,
            ShopChangeActionType.UPDATE,
            actor,
            previousValue,
            describeIntroduction(message)
        );
    }

    private String describeIntroduction(String message) {
        return message == null || message.isBlank() ? ShopChangeValueFormatter.unset() : message;
    }

    public boolean toggleBookmark(Long shopId, MemberId memberId) {
        if (shopBookmarkLoadPort.existsByShopIdAndMemberId(shopId, memberId)) {
            shopBookmarkSavePort.deleteByShopIdAndMemberId(shopId, memberId);
            return false;
        }
        shopLoadPort.findById(ShopId.of(shopId))
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));
        shopBookmarkSavePort.save(ShopBookmark.of(ShopId.of(shopId), memberId));
        return true;
    }

    private void validateStationExists(Long stationId) {
        if (!stationLoadPort.existsById(stationId)) {
            throw new ResourceNotFoundException(ApplicationErrorCode.STATION_NOT_FOUND);
        }
    }
}
