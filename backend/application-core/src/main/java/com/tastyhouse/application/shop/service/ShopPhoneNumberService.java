package com.tastyhouse.application.shop.service;

import org.springframework.stereotype.Service;

import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.model.ShopChangeActionType;
import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopChangeType;
import com.tastyhouse.domain.shop.model.ShopChangeValueFormatter;
import com.tastyhouse.domain.shop.model.ShopPhoneNumber;
import com.tastyhouse.domain.shop.model.ShopPhoneNumberRemoval;
import com.tastyhouse.domain.shop.model.ShopPhoneNumbers;
import com.tastyhouse.domain.shop.model.ShopPrimaryPhoneNumberChange;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;

@Service
class ShopPhoneNumberService {

    private final ShopPhoneNumberLoadPort shopPhoneNumberLoadPort;
    private final ShopPhoneNumberSavePort shopPhoneNumberSavePort;
    private final ShopLoadPort shopLoadPort;
    private final ShopSavePort shopSavePort;
    private final ShopChangeHistoryRecorder shopChangeHistoryRecorder;

    public ShopPhoneNumberService(
        ShopPhoneNumberLoadPort shopPhoneNumberLoadPort,
        ShopPhoneNumberSavePort shopPhoneNumberSavePort,
        ShopLoadPort shopLoadPort,
        ShopSavePort shopSavePort,
        ShopChangeHistoryRecorder shopChangeHistoryRecorder
    ) {
        this.shopPhoneNumberLoadPort = shopPhoneNumberLoadPort;
        this.shopPhoneNumberSavePort = shopPhoneNumberSavePort;
        this.shopLoadPort = shopLoadPort;
        this.shopSavePort = shopSavePort;
        this.shopChangeHistoryRecorder = shopChangeHistoryRecorder;
    }

    public Long addPhoneNumber(ShopId shopId, String phoneNumber, boolean virtual, ShopChangeActor actor) {
        ShopPhoneNumbers phoneNumbers = ShopPhoneNumbers.of(shopPhoneNumberLoadPort.findByShopId(shopId.value()));
        validateNotFull(phoneNumbers);

        boolean primary = phoneNumbers.isEmpty();
        ShopPhoneNumber saved = saveNewPhoneNumber(ShopPhoneNumber.of(shopId, phoneNumber, primary, virtual), actor);
        if (primary) {
            applyPrimaryChange(shopId, null, saved.getPhoneNumber(), actor);
        }
        return saved.getId();
    }

    public void deletePhoneNumber(ShopId shopId, Long id, ShopChangeActor actor) {
        ShopPhoneNumbers phoneNumbers = ShopPhoneNumbers.of(shopPhoneNumberLoadPort.findAllByShopIdForUpdate(shopId));
        phoneNumbers.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND));

        ShopPhoneNumberRemoval removal = phoneNumbers.remove(id);
        ShopPhoneNumber removed = removal.removed();
        shopPhoneNumberSavePort.deleteByIdImmediately(id);
        shopChangeHistoryRecorder.record(
            shopId,
            ShopChangeType.PHONE_NUMBER,
            ShopChangeActionType.DELETE,
            actor,
            describePhoneNumber(removed),
            null
        );

        if (!removal.primaryChanged()) {
            return;
        }

        ShopPhoneNumber newPrimary = removal.newPrimary();
        if (newPrimary != null) {
            shopPhoneNumberSavePort.save(newPrimary);
        }
        applyPrimaryChange(shopId, removed.getPhoneNumber(), numberOf(newPrimary), actor);
    }

    public void designatePrimary(ShopId shopId, Long id, ShopChangeActor actor) {
        ShopPhoneNumbers phoneNumbers = ShopPhoneNumbers.of(shopPhoneNumberLoadPort.findAllByShopIdForUpdate(shopId));
        phoneNumbers.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND));

        designate(shopId, phoneNumbers, id, actor);
    }

    public void assignPrimaryNumber(ShopId shopId, String phoneNumber, ShopChangeActor actor) {
        if (phoneNumber == null || phoneNumber.isBlank()) {
            return;
        }

        String requestedNumber = phoneNumber.strip();
        ShopPhoneNumbers phoneNumbers = ShopPhoneNumbers.of(shopPhoneNumberLoadPort.findAllByShopIdForUpdate(shopId));
        ShopPhoneNumber currentPrimary = phoneNumbers.findPrimary().orElse(null);
        if (currentPrimary != null && currentPrimary.getPhoneNumber().strip().equals(requestedNumber)) {
            return;
        }

        ShopPhoneNumber registered = phoneNumbers.findByNumber(requestedNumber).orElse(null);
        if (registered != null) {
            designate(shopId, phoneNumbers, registered.getId(), actor);
            return;
        }

        validateNotFull(phoneNumbers);
        ShopPhoneNumber added = saveNewPhoneNumber(ShopPhoneNumber.of(shopId, requestedNumber, false, false), actor);
        designate(shopId, phoneNumbers.with(added), added.getId(), actor);
    }

    private void designate(ShopId shopId, ShopPhoneNumbers phoneNumbers, Long id, ShopChangeActor actor) {
        ShopPrimaryPhoneNumberChange change = phoneNumbers.designate(id);
        change.releasedPrimaries().forEach(shopPhoneNumberSavePort::saveImmediately);
        shopPhoneNumberSavePort.save(change.newPrimary());
        applyPrimaryChange(shopId, numberOf(change.previousPrimary()), numberOf(change.newPrimary()), actor);
    }

    private void applyPrimaryChange(ShopId shopId, String previousNumber, String nextNumber, ShopChangeActor actor) {
        Shop shop = shopLoadPort.findByIdForUpdate(shopId)
            .orElseThrow(() -> new ResourceNotFoundException(ApplicationErrorCode.SHOP_NOT_FOUND));
        shop.changePhoneNumber(nextNumber);
        shopSavePort.save(shop);

        shopChangeHistoryRecorder.record(
            shopId,
            ShopChangeType.REPRESENTATIVE_PHONE,
            ShopChangeActionType.UPDATE,
            actor,
            describeRepresentativePhone(previousNumber),
            describeRepresentativePhone(nextNumber)
        );
    }

    private ShopPhoneNumber saveNewPhoneNumber(ShopPhoneNumber phoneNumber, ShopChangeActor actor) {
        ShopPhoneNumber saved = shopPhoneNumberSavePort.save(phoneNumber);
        shopChangeHistoryRecorder.record(
            saved.getShopId(),
            ShopChangeType.PHONE_NUMBER,
            ShopChangeActionType.CREATE,
            actor,
            null,
            describePhoneNumber(saved)
        );
        return saved;
    }

    private void validateNotFull(ShopPhoneNumbers phoneNumbers) {
        if (phoneNumbers.isFull()) {
            throw new ApplicationException(ApplicationErrorCode.SHOP_PHONE_NUMBER_LIMIT_EXCEEDED);
        }
    }

    private String numberOf(ShopPhoneNumber phoneNumber) {
        return phoneNumber == null ? null : phoneNumber.getPhoneNumber();
    }

    private String describePhoneNumber(ShopPhoneNumber phoneNumber) {
        if (phoneNumber.isVirtual()) {
            return phoneNumber.getPhoneNumber() + " (가상번호)";
        }
        return phoneNumber.getPhoneNumber();
    }

    private String describeRepresentativePhone(String phoneNumber) {
        return "대표번호: " + (phoneNumber == null ? ShopChangeValueFormatter.unset() : phoneNumber);
    }
}
