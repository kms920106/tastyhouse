package com.tastyhouse.domain.shop.model;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public final class ShopPhoneNumbers {

    public static final int MAX_COUNT = 10;

    private final List<ShopPhoneNumber> phoneNumbers;

    private ShopPhoneNumbers(List<ShopPhoneNumber> phoneNumbers) {
        this.phoneNumbers = List.copyOf(phoneNumbers);
    }

    public static ShopPhoneNumbers of(List<ShopPhoneNumber> phoneNumbers) {
        return new ShopPhoneNumbers(phoneNumbers);
    }

    public boolean isFull() {
        return phoneNumbers.size() >= MAX_COUNT;
    }

    public boolean isEmpty() {
        return phoneNumbers.isEmpty();
    }

    public Optional<ShopPhoneNumber> findPrimary() {
        return phoneNumbers.stream().filter(ShopPhoneNumber::isPrimary).findFirst();
    }

    public Optional<ShopPhoneNumber> findById(Long id) {
        return phoneNumbers.stream().filter(phoneNumber -> phoneNumber.getId().equals(id)).findFirst();
    }

    public Optional<ShopPhoneNumber> findByNumber(String phoneNumber) {
        String target = phoneNumber.strip();
        return phoneNumbers.stream()
            .filter(candidate -> candidate.getPhoneNumber().strip().equals(target))
            .findFirst();
    }

    public ShopPhoneNumbers with(ShopPhoneNumber added) {
        return new ShopPhoneNumbers(Stream.concat(phoneNumbers.stream(), Stream.of(added)).toList());
    }

    public ShopPhoneNumberRemoval remove(Long id) {
        ShopPhoneNumber removed = findById(id).orElseThrow();
        if (!removed.isPrimary()) {
            return new ShopPhoneNumberRemoval(removed, null, false);
        }

        ShopPhoneNumber newPrimary = phoneNumbers.stream()
            .filter(remaining -> !remaining.getId().equals(id))
            .findFirst()
            .orElse(null);
        if (newPrimary != null) {
            newPrimary.markPrimary();
        }
        return new ShopPhoneNumberRemoval(removed, newPrimary, true);
    }

    public ShopPrimaryPhoneNumberChange designate(Long id) {
        ShopPhoneNumber newPrimary = findById(id).orElseThrow();
        List<ShopPhoneNumber> releasedPrimaries = releasePrimariesExcept(newPrimary);
        newPrimary.markPrimary();
        return new ShopPrimaryPhoneNumberChange(releasedPrimaries, newPrimary);
    }

    private List<ShopPhoneNumber> releasePrimariesExcept(ShopPhoneNumber kept) {
        List<ShopPhoneNumber> releasedPrimaries = phoneNumbers.stream()
            .filter(ShopPhoneNumber::isPrimary)
            .filter(phoneNumber -> !phoneNumber.getId().equals(kept.getId()))
            .toList();
        releasedPrimaries.forEach(ShopPhoneNumber::unmarkPrimary);
        return releasedPrimaries;
    }
}
