package com.tastyhouse.application.shop.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.LongStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

import com.tastyhouse.domain.shop.model.Shop;
import com.tastyhouse.domain.shop.model.ShopChangeActionType;
import com.tastyhouse.domain.shop.model.ShopChangeActor;
import com.tastyhouse.domain.shop.model.ShopChangeHistory;
import com.tastyhouse.domain.shop.model.ShopChangeType;
import com.tastyhouse.domain.shop.model.ShopPhoneNumber;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.domain.shop.vo.StationId;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberSavePort;
import com.tastyhouse.application.shop.port.out.write.ShopSavePort;
import com.tastyhouse.testsupport.shop.service.RecordingShopChangeHistorySavePort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ShopPhoneNumberServiceTest {

    private static final ShopId SHOP_ID = ShopId.of(1L);
    private static final Long ADDED_ID = 100L;
    private static final ShopChangeActor ACTOR = ShopChangeActor.admin(99L);
    private static final String PRIMARY_NUMBER = "02-111-1111";
    private static final String OTHER_NUMBER = "02-222-2222";
    private static final String NEW_NUMBER = "02-999-9999";

    private ShopPhoneNumberLoadPort phoneNumberLoadPort;
    private ShopPhoneNumberSavePort phoneNumberSavePort;
    private ShopLoadPort shopLoadPort;
    private ShopSavePort shopSavePort;
    private RecordingShopChangeHistorySavePort historySavePort;
    private ShopPhoneNumberService service;
    private Shop shop;

    @BeforeEach
    void setUp() {
        phoneNumberLoadPort = mock(ShopPhoneNumberLoadPort.class);
        phoneNumberSavePort = mock(ShopPhoneNumberSavePort.class);
        shopLoadPort = mock(ShopLoadPort.class);
        shopSavePort = mock(ShopSavePort.class);
        historySavePort = new RecordingShopChangeHistorySavePort();
        service = new ShopPhoneNumberService(
            phoneNumberLoadPort,
            phoneNumberSavePort,
            shopLoadPort,
            shopSavePort,
            new ShopChangeHistoryRecorder(historySavePort)
        );

        shop = Shop.of(
            StationId.of(1L), "상점명", BigDecimal.valueOf(37.5), BigDecimal.valueOf(127.0), "도로명", "지번", null
        );
        shop.changePhoneNumber(PRIMARY_NUMBER);
        when(shopLoadPort.findByIdForUpdate(SHOP_ID)).thenReturn(Optional.of(shop));
        when(phoneNumberSavePort.save(any())).thenAnswer(invocation -> persisted(invocation.getArgument(0)));
    }

    @Test
    @DisplayName("첫 번호를 추가하면 대표가 되고 가게 대표번호와 이력 2건이 남는다")
    void addPhoneNumber_first_becomesPrimary() {
        when(phoneNumberLoadPort.findByShopId(SHOP_ID.value())).thenReturn(List.of());

        Long id = service.addPhoneNumber(SHOP_ID, NEW_NUMBER, false, ACTOR);

        assertThat(id).isEqualTo(ADDED_ID);
        assertThat(shop.getPhoneNumber()).isEqualTo(NEW_NUMBER);
        assertThat(historySavePort.savedOf(ShopChangeType.PHONE_NUMBER)).hasSize(1);
        assertRepresentativeHistory("대표번호: 미설정", "대표번호: " + NEW_NUMBER);
    }

    @Test
    @DisplayName("마지막 번호를 삭제하면 가게 대표번호가 비고 미설정 이력이 남는다")
    void deletePhoneNumber_last_clearsShopPhoneNumber() {
        givenPhoneNumbers(phoneNumber(1L, PRIMARY_NUMBER, true));

        service.deletePhoneNumber(SHOP_ID, 1L, ACTOR);

        verify(phoneNumberSavePort).deleteByIdImmediately(1L);
        verify(phoneNumberSavePort, never()).save(any());
        verify(shopSavePort).save(shop);
        assertThat(shop.getPhoneNumber()).isNull();
        assertRepresentativeHistory("대표번호: " + PRIMARY_NUMBER, "대표번호: 미설정");
    }

    @Test
    @DisplayName("대표번호를 삭제하면 남은 첫 번호가 대표가 되고 가게 대표번호도 바뀐다")
    void deletePhoneNumber_primary_promotesNext() {
        ShopPhoneNumber other = phoneNumber(2L, OTHER_NUMBER, false);
        givenPhoneNumbers(phoneNumber(1L, PRIMARY_NUMBER, true), other);

        service.deletePhoneNumber(SHOP_ID, 1L, ACTOR);

        InOrder inOrder = inOrder(phoneNumberSavePort);
        inOrder.verify(phoneNumberSavePort).deleteByIdImmediately(1L);
        inOrder.verify(phoneNumberSavePort).save(other);
        assertThat(other.isPrimary()).isTrue();
        assertThat(shop.getPhoneNumber()).isEqualTo(OTHER_NUMBER);
        assertRepresentativeHistory("대표번호: " + PRIMARY_NUMBER, "대표번호: " + OTHER_NUMBER);
    }

    @Test
    @DisplayName("대표가 아닌 번호를 삭제하면 가게를 건드리지 않는다")
    void deletePhoneNumber_nonPrimary_leavesShop() {
        givenPhoneNumbers(phoneNumber(1L, PRIMARY_NUMBER, true), phoneNumber(2L, OTHER_NUMBER, false));

        service.deletePhoneNumber(SHOP_ID, 2L, ACTOR);

        verifyNoInteractions(shopLoadPort, shopSavePort);
        assertThat(historySavePort.saved()).extracting(ShopChangeHistory::getActionType)
            .containsExactly(ShopChangeActionType.DELETE);
    }

    @Test
    @DisplayName("목록에 없는 번호의 삭제와 대표 지정은 SHOP_PHONE_NUMBER_NOT_FOUND다")
    void unknownPhoneNumber_isNotFound() {
        givenPhoneNumbers(phoneNumber(1L, PRIMARY_NUMBER, true));

        assertThatThrownBy(() -> service.deletePhoneNumber(SHOP_ID, 9L, ACTOR))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND);
        assertThatThrownBy(() -> service.designatePrimary(SHOP_ID, 9L, ACTOR))
            .isInstanceOf(ResourceNotFoundException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND);
        verify(phoneNumberSavePort, never()).deleteByIdImmediately(any());
    }

    @Test
    @DisplayName("대표가 이미 둘이면 해제한 번호를 모두 저장하고 마지막 대표를 이전 값으로 남긴다")
    void designatePrimary_savesEveryReleasedPrimary() {
        ShopPhoneNumber first = phoneNumber(1L, PRIMARY_NUMBER, true);
        ShopPhoneNumber second = phoneNumber(2L, OTHER_NUMBER, true);
        ShopPhoneNumber target = phoneNumber(3L, NEW_NUMBER, false);
        givenPhoneNumbers(first, second, target);

        service.designatePrimary(SHOP_ID, 3L, ACTOR);

        InOrder inOrder = inOrder(phoneNumberSavePort);
        inOrder.verify(phoneNumberSavePort).saveImmediately(first);
        inOrder.verify(phoneNumberSavePort).saveImmediately(second);
        inOrder.verify(phoneNumberSavePort).save(target);
        assertRepresentativeHistory("대표번호: " + OTHER_NUMBER, "대표번호: " + NEW_NUMBER);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    @DisplayName("빈 번호로 대표를 맞추면 목록도 가게도 읽거나 쓰지 않는다")
    void assignPrimaryNumber_blank_doesNothing(String phoneNumber) {
        service.assignPrimaryNumber(SHOP_ID, phoneNumber, ACTOR);

        verifyNoInteractions(phoneNumberLoadPort, phoneNumberSavePort, shopLoadPort, shopSavePort);
        assertThat(historySavePort.saved()).isEmpty();
    }

    @Test
    @DisplayName("현재 대표와 같은 번호면 저장도 이력도 없다")
    void assignPrimaryNumber_samePrimary_doesNothing() {
        givenPhoneNumbers(phoneNumber(1L, PRIMARY_NUMBER, true));

        service.assignPrimaryNumber(SHOP_ID, " " + PRIMARY_NUMBER + " ", ACTOR);

        verifyNoInteractions(phoneNumberSavePort, shopLoadPort, shopSavePort);
        assertThat(historySavePort.saved()).isEmpty();
    }

    @Test
    @DisplayName("목록에 있는 다른 번호면 추가하지 않고 그 번호를 대표로 지정한다")
    void assignPrimaryNumber_registered_designates() {
        ShopPhoneNumber primary = phoneNumber(1L, PRIMARY_NUMBER, true);
        ShopPhoneNumber other = phoneNumber(2L, OTHER_NUMBER, false);
        givenPhoneNumbers(primary, other);

        service.assignPrimaryNumber(SHOP_ID, OTHER_NUMBER, ACTOR);

        assertThat(primary.isPrimary()).isFalse();
        assertThat(other.isPrimary()).isTrue();
        assertThat(shop.getPhoneNumber()).isEqualTo(OTHER_NUMBER);
        assertThat(historySavePort.savedOf(ShopChangeType.PHONE_NUMBER)).isEmpty();
        assertRepresentativeHistory("대표번호: " + PRIMARY_NUMBER, "대표번호: " + OTHER_NUMBER);
    }

    @Test
    @DisplayName("목록에 없는 번호면 잠근 목록을 써서 추가하고 대표로 지정한다")
    void assignPrimaryNumber_unregistered_addsAndDesignates() {
        ShopPhoneNumber primary = phoneNumber(1L, PRIMARY_NUMBER, true);
        givenPhoneNumbers(primary);

        service.assignPrimaryNumber(SHOP_ID, NEW_NUMBER, ACTOR);

        verify(phoneNumberLoadPort).findAllByShopIdForUpdate(SHOP_ID);
        verify(phoneNumberLoadPort, never()).findByShopId(any());
        assertThat(primary.isPrimary()).isFalse();
        assertThat(shop.getPhoneNumber()).isEqualTo(NEW_NUMBER);
        assertThat(historySavePort.savedOf(ShopChangeType.PHONE_NUMBER)).singleElement()
            .returns(ShopChangeActionType.CREATE, ShopChangeHistory::getActionType);
        assertRepresentativeHistory("대표번호: " + PRIMARY_NUMBER, "대표번호: " + NEW_NUMBER);
    }

    @Test
    @DisplayName("번호가 10개면 새 번호는 거절하지만 목록에 있는 번호는 대표로 지정한다")
    void assignPrimaryNumber_full_rejectsOnlyNewNumber() {
        List<ShopPhoneNumber> full = LongStream.rangeClosed(1, 10)
            .mapToObj(id -> phoneNumber(id, "02-000-000" + id, id == 1))
            .toList();
        givenPhoneNumbers(full.toArray(ShopPhoneNumber[]::new));

        assertThatThrownBy(() -> service.assignPrimaryNumber(SHOP_ID, NEW_NUMBER, ACTOR))
            .isInstanceOf(ApplicationException.class)
            .hasFieldOrPropertyWithValue("errorCode", ApplicationErrorCode.SHOP_PHONE_NUMBER_LIMIT_EXCEEDED);
        verify(phoneNumberSavePort, never()).save(any());

        service.assignPrimaryNumber(SHOP_ID, "02-000-0002", ACTOR);
        assertThat(shop.getPhoneNumber()).isEqualTo("02-000-0002");
    }

    private void givenPhoneNumbers(ShopPhoneNumber... phoneNumbers) {
        when(phoneNumberLoadPort.findAllByShopIdForUpdate(SHOP_ID)).thenReturn(List.of(phoneNumbers));
    }

    private void assertRepresentativeHistory(String previousValue, String newValue) {
        assertThat(historySavePort.savedOf(ShopChangeType.REPRESENTATIVE_PHONE)).singleElement()
            .returns(previousValue, ShopChangeHistory::getPreviousValue)
            .returns(newValue, ShopChangeHistory::getNewValue)
            .returns(ACTOR.actorId(), ShopChangeHistory::getActorId);
    }

    private static ShopPhoneNumber persisted(ShopPhoneNumber phoneNumber) {
        return phoneNumber.getId() == null
            ? phoneNumber(ADDED_ID, phoneNumber.getPhoneNumber(), phoneNumber.isPrimary())
            : phoneNumber;
    }

    private static ShopPhoneNumber phoneNumber(Long id, String phoneNumber, boolean primary) {
        return ShopPhoneNumber.reconstitute(id, SHOP_ID, phoneNumber, primary, false, null, null);
    }
}
