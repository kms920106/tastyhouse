package com.tastyhouse.domain.product.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.tastyhouse.domain.exception.DomainErrorCode;
import com.tastyhouse.domain.exception.DomainException;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductOptionGroupId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProductOptionGroupTest {

    @Test
    @DisplayName("of로 생성하면 미영속 상태(식별자 없음)다")
    void of_createsTransientOptionGroup() {
        ProductOptionGroup group = ProductOptionGroup.of(
            ProductId.of(1L), "맵기 선택", "매운 정도를 선택하세요", true, false, 1, 1, 1, true,
            ProductOptionGroupType.NORMAL
        );

        assertThat(group.getId()).isNull();
        assertThat(group.getProductId()).isEqualTo(ProductId.of(1L));
        assertThat(group.getName()).isEqualTo("맵기 선택");
        assertThat(group.isRequired()).isTrue();
        assertThat(group.isMultipleSelect()).isFalse();
        assertThat(group.getMinSelect()).isEqualTo(1);
        assertThat(group.getMaxSelect()).isEqualTo(1);
    }

    @Test
    @DisplayName("update는 그룹 정보를 변경한다")
    void update_changesFields() {
        ProductOptionGroup group = ProductOptionGroup.of(
            ProductId.of(1L), "맵기 선택", "매운 정도를 선택하세요", true, false, 1, 1, 1, true,
            ProductOptionGroupType.NORMAL
        );

        group.update("토핑 선택", "추가 토핑을 선택하세요", false, true, 0, 3, 2, false);

        assertThat(group.getName()).isEqualTo("토핑 선택");
        assertThat(group.getDescription()).isEqualTo("추가 토핑을 선택하세요");
        assertThat(group.isRequired()).isFalse();
        assertThat(group.isMultipleSelect()).isTrue();
        assertThat(group.getMinSelect()).isZero();
        assertThat(group.getMaxSelect()).isEqualTo(3);
        assertThat(group.getSort()).isEqualTo(2);
        assertThat(group.isVisible()).isFalse();
    }

    @Test
    @DisplayName("reconstitute는 DB 상태로부터 식별자를 포함해 재구성한다")
    void reconstitute_restoresPersistedState() {
        ProductOptionGroup group = ProductOptionGroup.reconstitute(
            1L, ProductId.of(10L), "맵기 선택", "매운 정도를 선택하세요", true, false, 1, 1, 1, true,
            ProductOptionGroupType.NORMAL
        );

        assertThat(group.getId()).isEqualTo(1L);
        assertThat(group.getProductOptionGroupId()).isEqualTo(ProductOptionGroupId.of(1L));
    }

    @Test
    @DisplayName("미영속 상태에서 getProductOptionGroupId를 호출하면 불변식 위반으로 예외가 발생한다")
    void getProductOptionGroupId_onTransient_throws() {
        ProductOptionGroup group = ProductOptionGroup.of(
            ProductId.of(1L), "맵기 선택", "매운 정도를 선택하세요", true, false, 1, 1, 1, true,
            ProductOptionGroupType.NORMAL
        );

        assertThatThrownBy(group::getProductOptionGroupId)
            .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    @DisplayName("of는 1 미만의 최대 선택 개수를 거절한다")
    void of_rejectsMaxSelectBelowOne(int maxSelect) {
        assertThatThrownBy(() -> groupWithMaxSelect(maxSelect))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getErrorCode())
                .isEqualTo(DomainErrorCode.PRODUCT_OPTION_GROUP_MAX_SELECT_INVALID));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    @DisplayName("update는 1 미만의 최대 선택 개수를 거절하고 기존 값을 바꾸지 않는다")
    void update_rejectsMaxSelectBelowOneWithoutChange(int maxSelect) {
        ProductOptionGroup group = groupWithMaxSelect(3);

        assertThatThrownBy(() -> group.update("토핑 선택", "추가 토핑", false, true, 0, maxSelect, 2, false))
            .isInstanceOfSatisfying(DomainException.class, e -> assertThat(e.getErrorCode())
                .isEqualTo(DomainErrorCode.PRODUCT_OPTION_GROUP_MAX_SELECT_INVALID));

        assertThat(group.getName()).isEqualTo("맵기 선택");
        assertThat(group.getMaxSelect()).isEqualTo(3);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 1)
    @DisplayName("of와 update는 비운 최대 선택 개수와 1을 허용한다")
    void ofAndUpdate_acceptNullAndOne(Integer maxSelect) {
        assertThat(groupWithMaxSelect(maxSelect).getMaxSelect()).isEqualTo(maxSelect);

        ProductOptionGroup group = groupWithMaxSelect(3);
        group.update("토핑 선택", "추가 토핑", false, true, 0, maxSelect, 2, false);

        assertThat(group.getMaxSelect()).isEqualTo(maxSelect);
    }

    @Test
    @DisplayName("reconstitute는 이미 저장된 최대 선택 개수 0도 읽는다")
    void reconstitute_acceptsPersistedZeroMaxSelect() {
        ProductOptionGroup group = ProductOptionGroup.reconstitute(
            1L, ProductId.of(10L), "맵기 선택", "매운 정도를 선택하세요", true, false, 0, 0, 1, true,
            ProductOptionGroupType.NORMAL
        );

        assertThat(group.getMaxSelect()).isZero();
    }

    private static ProductOptionGroup groupWithMaxSelect(Integer maxSelect) {
        return ProductOptionGroup.of(
            ProductId.of(1L), "맵기 선택", "매운 정도를 선택하세요", false, true, 0, maxSelect, 1, true,
            ProductOptionGroupType.NORMAL
        );
    }
}
