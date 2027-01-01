package com.tastyhouse.domain.shop.model;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.stream.LongStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.shop.vo.ShopId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ShopPhoneNumbersTest {

    @Test
    @DisplayName("대표번호를 삭제하면 남은 번호 중 목록의 첫 번호가 대표를 이어받는다")
    void remove_primary_promotesFirstRemaining() {
        ShopPhoneNumber first = phoneNumber(1L, "02-111-1111", false);
        ShopPhoneNumber primary = phoneNumber(2L, "02-222-2222", true);
        ShopPhoneNumber last = phoneNumber(3L, "02-333-3333", false);

        ShopPhoneNumberRemoval removal = ShopPhoneNumbers.of(List.of(first, primary, last)).remove(2L);

        assertThat(removal.removed()).isSameAs(primary);
        assertThat(removal.newPrimary()).isSameAs(first);
        assertThat(removal.primaryChanged()).isTrue();
        assertThat(first.isPrimary()).isTrue();
        assertThat(last.isPrimary()).isFalse();
    }

    @Test
    @DisplayName("대표가 아닌 번호를 삭제하면 대표는 바뀌지 않는다")
    void remove_nonPrimary_keepsPrimary() {
        ShopPhoneNumber primary = phoneNumber(1L, "02-111-1111", true);
        ShopPhoneNumber other = phoneNumber(2L, "02-222-2222", false);

        ShopPhoneNumberRemoval removal = ShopPhoneNumbers.of(List.of(primary, other)).remove(2L);

        assertThat(removal.removed()).isSameAs(other);
        assertThat(removal.newPrimary()).isNull();
        assertThat(removal.primaryChanged()).isFalse();
        assertThat(primary.isPrimary()).isTrue();
    }

    @Test
    @DisplayName("마지막 번호를 삭제하면 이어받을 번호 없이 대표가 바뀐 것으로 판정한다")
    void remove_lastNumber_changesPrimaryToNone() {
        ShopPhoneNumberRemoval removal =
            ShopPhoneNumbers.of(List.of(phoneNumber(1L, "02-111-1111", true))).remove(1L);

        assertThat(removal.newPrimary()).isNull();
        assertThat(removal.primaryChanged()).isTrue();
    }

    @Test
    @DisplayName("대표를 지정하면 기존 대표가 해제된다")
    void designate_releasesPreviousPrimary() {
        ShopPhoneNumber previous = phoneNumber(1L, "02-111-1111", true);
        ShopPhoneNumber target = phoneNumber(2L, "02-222-2222", false);

        ShopPrimaryPhoneNumberChange change = ShopPhoneNumbers.of(List.of(previous, target)).designate(2L);

        assertThat(change.previousPrimary()).isSameAs(previous);
        assertThat(change.newPrimary()).isSameAs(target);
        assertThat(previous.isPrimary()).isFalse();
        assertThat(target.isPrimary()).isTrue();
    }

    @Test
    @DisplayName("대표가 이미 둘이면 지정할 때 대상을 뺀 대표를 모두 해제한다")
    void designate_releasesEveryOtherPrimary() {
        ShopPhoneNumber first = phoneNumber(1L, "02-111-1111", true);
        ShopPhoneNumber second = phoneNumber(2L, "02-222-2222", true);
        ShopPhoneNumber target = phoneNumber(3L, "02-333-3333", false);

        ShopPrimaryPhoneNumberChange change = ShopPhoneNumbers.of(List.of(first, second, target)).designate(3L);

        assertThat(change.releasedPrimaries()).containsExactly(first, second);
        assertThat(List.of(first, second)).noneMatch(ShopPhoneNumber::isPrimary);
        assertThat(target.isPrimary()).isTrue();
    }

    @Test
    @DisplayName("이미 대표인 번호를 다시 지정하면 이전 대표 없이 대표로 남는다")
    void designate_currentPrimary_hasNoPreviousPrimary() {
        ShopPhoneNumber primary = phoneNumber(1L, "02-111-1111", true);

        ShopPrimaryPhoneNumberChange change = ShopPhoneNumbers.of(List.of(primary)).designate(1L);

        assertThat(change.previousPrimary()).isNull();
        assertThat(change.newPrimary()).isSameAs(primary);
        assertThat(primary.isPrimary()).isTrue();
    }

    @Test
    @DisplayName("10개면 가득 찼고 9개면 아니다")
    void isFull_atMaxCount() {
        assertThat(phoneNumbersOf(9).isFull()).isFalse();
        assertThat(phoneNumbersOf(10).isFull()).isTrue();
    }

    @Test
    @DisplayName("번호는 양끝 공백을 빼고 비교하며 하이픈이 다르면 다른 번호다")
    void findByNumber_ignoresSurroundingWhitespace() {
        ShopPhoneNumber registered = phoneNumber(1L, "02-111-1111", true);
        ShopPhoneNumbers phoneNumbers = ShopPhoneNumbers.of(List.of(registered));

        assertThat(phoneNumbers.findByNumber(" 02-111-1111 ")).containsSame(registered);
        assertThat(phoneNumbers.findByNumber("021111111")).isEmpty();
    }

    @Test
    @DisplayName("목록에 없는 번호는 찾을 수 없고 삭제와 지정은 실패한다")
    void unknownId_isNotFound() {
        ShopPhoneNumbers phoneNumbers = ShopPhoneNumbers.of(List.of(phoneNumber(1L, "02-111-1111", true)));

        assertThat(phoneNumbers.findById(9L)).isEmpty();
        assertThatThrownBy(() -> phoneNumbers.remove(9L)).isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> phoneNumbers.designate(9L)).isInstanceOf(NoSuchElementException.class);
    }

    private static ShopPhoneNumbers phoneNumbersOf(int count) {
        return ShopPhoneNumbers.of(LongStream.rangeClosed(1, count)
            .mapToObj(id -> phoneNumber(id, "02-000-" + id, id == 1))
            .toList());
    }

    private static ShopPhoneNumber phoneNumber(Long id, String phoneNumber, boolean primary) {
        return ShopPhoneNumber.reconstitute(id, ShopId.of(1L), phoneNumber, primary, false, null, null);
    }
}
