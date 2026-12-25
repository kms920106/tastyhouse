package com.tastyhouse.domain.product.model;

import java.time.LocalDateTime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.product.vo.ProductOptionGroupId;
import com.tastyhouse.domain.product.vo.ProductOptionId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductOptionTest {

    @Test
    @DisplayName("of로 생성하면 미영속 상태(식별자 없음)이고 추가금액 null은 0으로 보정된다")
    void of_createsTransientOption_withNullAdditionalPriceDefaultedToZero() {
        ProductOption option = ProductOption.of(ProductOptionGroupId.of(1L), "곱빼기", null, 1, false, null, true, null, null);

        assertThat(option.getId()).isNull();
        assertThat(option.getOptionGroupId()).isEqualTo(ProductOptionGroupId.of(1L));
        assertThat(option.getName()).isEqualTo("곱빼기");
        assertThat(option.getAdditionalPrice()).isZero();
        assertThat(option.isSoldOut()).isFalse();
        assertThat(option.isVisible()).isTrue();
    }

    @Test
    @DisplayName("update는 이름·추가금액·정렬순서·품절·노출여부를 변경한다")
    void update_changesFields() {
        ProductOption option = ProductOption.of(ProductOptionGroupId.of(1L), "곱빼기", 1000, 1, false, null, true, null, null);

        option.update("아주곱빼기", 2000, 2, true, false, null, null);

        assertThat(option.getName()).isEqualTo("아주곱빼기");
        assertThat(option.getAdditionalPrice()).isEqualTo(2000);
        assertThat(option.getSort()).isEqualTo(2);
        assertThat(option.isSoldOut()).isTrue();
        assertThat(option.isVisible()).isFalse();
    }

    @Test
    @DisplayName("reconstitute는 DB 상태로부터 식별자를 포함해 재구성한다")
    void reconstitute_restoresPersistedState() {
        ProductOption option = ProductOption.reconstitute(1L, ProductOptionGroupId.of(10L), "곱빼기", 1000, 1, false, null, true, null, null);

        assertThat(option.getId()).isEqualTo(1L);
        assertThat(option.getProductOptionId()).isEqualTo(ProductOptionId.of(1L));
    }

    @Test
    @DisplayName("미영속 상태에서 getProductOptionId를 호출하면 불변식 위반으로 예외가 발생한다")
    void getProductOptionId_onTransient_throws() {
        ProductOption option = ProductOption.of(ProductOptionGroupId.of(1L), "곱빼기", 1000, 1, false, null, true, null, null);

        assertThatThrownBy(option::getProductOptionId)
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("품절 해제 시각이 지금이거나 지났을 때만 기한이 끝난 품절이다")
    void isSoldOutExpired_onlyWhenDeadlineReached() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 24, 12, 0);
        ProductOption option = ProductOption.reconstitute(
            1L, ProductOptionGroupId.of(10L), "곱빼기", 1000, 1, false, null, true, null, null);

        option.markSoldOut(now.plusNanos(1));
        assertThat(option.isSoldOutExpired(now)).isFalse();

        option.markSoldOut(now);
        assertThat(option.isSoldOutExpired(now)).isTrue();

        option.markSoldOut(now.minusNanos(1));
        assertThat(option.isSoldOutExpired(now)).isTrue();
    }

    @Test
    @DisplayName("해제 시각이 없는 무기한 품절과 품절이 아닌 상태는 기한이 끝난 품절이 아니다")
    void isSoldOutExpired_falseWhenIndefiniteOrNotSoldOut() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 24, 12, 0);
        ProductOption option = ProductOption.reconstitute(
            1L, ProductOptionGroupId.of(10L), "곱빼기", 1000, 1, false, null, true, null, null);

        assertThat(option.isSoldOutExpired(now)).isFalse();

        option.markSoldOut(null);
        assertThat(option.isSoldOutExpired(now)).isFalse();
    }
}
