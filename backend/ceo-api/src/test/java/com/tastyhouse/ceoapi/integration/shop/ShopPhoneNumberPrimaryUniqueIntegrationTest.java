package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShopPhoneNumberPrimaryUniqueIntegrationTest extends IntegrationTestSupport {

    private static final String UNIQUE_KEY = "uk_shop_phone_number_primary";
    private static final String PRIMARY_PHONE_NUMBER = "02-111-1111";
    private static final String SECONDARY_PHONE_NUMBER = "02-222-2222";
    private static final String THIRD_PHONE_NUMBER = "02-333-3333";

    private long ceoId;
    private long shopId;
    private long primaryPhoneNumberId;

    @BeforeEach
    void seedPrimaryPhoneNumber() {
        ceoId = fixtures.insertCeo("phone-primary-unique-ceo");
        shopId = fixtures.insertShop(ceoId, "대표번호 제약 테스트 가게");
        primaryPhoneNumberId = fixtures.insertPhoneNumber(shopId, PRIMARY_PHONE_NUMBER, true);
    }

    @Test
    @DisplayName("U1 대표가 있는 가게에 대표 행을 직접 INSERT하면 uk_shop_phone_number_primary 위반이고 대표는 그대로 1건이다")
    void insertingSecondPrimaryIsRejected() {
        assertThatThrownBy(() -> fixtures.insertPhoneNumber(shopId, SECONDARY_PHONE_NUMBER, true))
            .isInstanceOf(DuplicateKeyException.class)
            .hasMessageContaining(UNIQUE_KEY);

        assertThat(primaryPhoneNumberIds(shopId)).containsExactly(primaryPhoneNumberId);
    }

    @Test
    @DisplayName("U2 같은 가게의 일반 번호를 대표로 직접 UPDATE하면 uk_shop_phone_number_primary 위반이고 대표는 그대로 1건이다")
    void updatingSecondPhoneNumberToPrimaryIsRejected() {
        long secondaryPhoneNumberId = fixtures.insertPhoneNumber(shopId, SECONDARY_PHONE_NUMBER, false);

        assertThatThrownBy(() -> jdbc.update(
            "UPDATE SHOP_PHONE_NUMBER SET is_primary = 1 WHERE id = ?", secondaryPhoneNumberId))
            .isInstanceOf(DuplicateKeyException.class)
            .hasMessageContaining(UNIQUE_KEY);

        assertThat(primaryPhoneNumberIds(shopId)).containsExactly(primaryPhoneNumberId);
    }

    @Test
    @DisplayName("U3 대조: 같은 가게의 일반 번호 2건과 다른 가게의 대표 1건은 모두 저장된다")
    void nonPrimaryPhoneNumbersAndOtherShopPrimaryAreAllowed() {
        fixtures.insertPhoneNumber(shopId, SECONDARY_PHONE_NUMBER, false);
        fixtures.insertPhoneNumber(shopId, THIRD_PHONE_NUMBER, false);
        long otherShopId = fixtures.insertShop(ceoId, "대표번호 제약 테스트 다른 가게");
        long otherPrimaryId = fixtures.insertPhoneNumber(otherShopId, PRIMARY_PHONE_NUMBER, true);

        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_PHONE_NUMBER WHERE shop_id = ?", Integer.class, shopId)).isEqualTo(3);
        assertThat(primaryPhoneNumberIds(shopId)).containsExactly(primaryPhoneNumberId);
        assertThat(primaryPhoneNumberIds(otherShopId)).containsExactly(otherPrimaryId);
    }

    private List<Long> primaryPhoneNumberIds(long targetShopId) {
        return jdbc.queryForList(
            "SELECT id FROM SHOP_PHONE_NUMBER WHERE shop_id = ? AND is_primary = 1", Long.class, targetShopId);
    }
}
