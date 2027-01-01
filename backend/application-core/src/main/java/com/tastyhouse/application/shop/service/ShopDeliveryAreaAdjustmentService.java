package com.tastyhouse.application.shop.service;

import java.util.List;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.shop.model.DeliveryAreaAdjustmentStatus;
import com.tastyhouse.domain.shop.model.ShopChangeActionType;
import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopChangeType;
import com.tastyhouse.domain.shop.model.ShopDeliveryAreaAdjustmentRequest;
import com.tastyhouse.domain.shop.model.ShopRequestType;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryAreaAdjustmentRequestLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryAreaAdjustmentRequestSavePort;

@Service
class ShopDeliveryAreaAdjustmentService {

    private final ShopDeliveryAreaAdjustmentRequestLoadPort shopDeliveryAreaAdjustmentRequestLoadPort;
    private final ShopDeliveryAreaAdjustmentRequestSavePort shopDeliveryAreaAdjustmentRequestSavePort;
    private final ShopChangeHistoryRecorder shopChangeHistoryRecorder;
    private final ShopRequestIndexRecorder shopRequestIndexRecorder;

    public ShopDeliveryAreaAdjustmentService(
        ShopDeliveryAreaAdjustmentRequestLoadPort shopDeliveryAreaAdjustmentRequestLoadPort,
        ShopDeliveryAreaAdjustmentRequestSavePort shopDeliveryAreaAdjustmentRequestSavePort,
        ShopChangeHistoryRecorder shopChangeHistoryRecorder,
        ShopRequestIndexRecorder shopRequestIndexRecorder
    ) {
        this.shopDeliveryAreaAdjustmentRequestLoadPort = shopDeliveryAreaAdjustmentRequestLoadPort;
        this.shopDeliveryAreaAdjustmentRequestSavePort = shopDeliveryAreaAdjustmentRequestSavePort;
        this.shopChangeHistoryRecorder = shopChangeHistoryRecorder;
        this.shopRequestIndexRecorder = shopRequestIndexRecorder;
    }

    public Long request(
        ShopId shopId,
        String counterpartShopName,
        String counterpartBusinessNumber,
        String franchiseName,
        String reason,
        UploadedFileId consentFileId,
        ShopChangeActor actor
    ) {
        List<DeliveryAreaAdjustmentStatus> openStatuses = List.copyOf(DeliveryAreaAdjustmentStatus.openStatuses());
        if (shopDeliveryAreaAdjustmentRequestLoadPort.existsByShopIdAndStatusIn(shopId, openStatuses)) {
            throw new ApplicationException(ApplicationErrorCode.SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST_ALREADY_PENDING);
        }

        ShopDeliveryAreaAdjustmentRequest saved = shopDeliveryAreaAdjustmentRequestSavePort.save(
            ShopDeliveryAreaAdjustmentRequest.of(
                shopId,
                counterpartShopName,
                counterpartBusinessNumber,
                franchiseName,
                reason,
                consentFileId
            )
        );

        shopChangeHistoryRecorder.record(
            shopId,
            ShopChangeType.DELIVERY_AREA_ADJUSTMENT,
            ShopChangeActionType.CREATE,
            actor,
            null,
            describeAdjustmentRequest(saved)
        );

        shopRequestIndexRecorder.record(
            shopId,
            ShopRequestType.DELIVERY_AREA_ADJUSTMENT,
            saved.getId(),
            describeAdjustmentRequest(saved),
            saved.getConsentFileId(),
            actor.actorId()
        );
        return saved.getId();
    }

    private String describeAdjustmentRequest(ShopDeliveryAreaAdjustmentRequest request) {
        return request.getCounterpartShopName() + " (" + request.getFranchiseName() + ")";
    }

    public void startProgress(Long requestId) {
        ShopDeliveryAreaAdjustmentRequest request = shopDeliveryAreaAdjustmentRequestLoadPort.findByIdForUpdate(requestId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST_NOT_FOUND));
        request.startProgress();
        shopDeliveryAreaAdjustmentRequestSavePort.save(request);
        shopRequestIndexRecorder.syncAdjustmentStatus(requestId, request.getStatus(), null);
    }

    public void complete(Long requestId) {
        ShopDeliveryAreaAdjustmentRequest request = shopDeliveryAreaAdjustmentRequestLoadPort.findByIdForUpdate(requestId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST_NOT_FOUND));
        request.complete();
        shopDeliveryAreaAdjustmentRequestSavePort.save(request);
        shopRequestIndexRecorder.syncAdjustmentStatus(requestId, request.getStatus(), null);
    }

    public void reject(Long requestId, String reason) {
        ShopDeliveryAreaAdjustmentRequest request = shopDeliveryAreaAdjustmentRequestLoadPort.findByIdForUpdate(requestId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST_NOT_FOUND));
        request.reject(reason);
        shopDeliveryAreaAdjustmentRequestSavePort.save(request);
        shopRequestIndexRecorder.syncAdjustmentStatus(requestId, request.getStatus(), reason);
    }
}
