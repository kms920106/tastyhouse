package com.tastyhouse.domain.order.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderLineOptionAmountsTest {

    @ParameterizedTest(name = "할인 적용 단가 {0}, 추가금 {1}, 개인컵 할인 {2} → {3}")
    @CsvSource({
        "3000, 0, 300, 300",
        "500, 0, 500, 500",
        "500, 0, 1000, 500",
        "500, 200, 1000, 700",
        "1000, -2000, 300, 0",
        "500, 0, 0, 0"
    })
    @DisplayName("개인컵 할인은 할인 적용 단가와 옵션 추가금을 더한 메뉴 금액까지만 적용한다")
    void applicablePersonalCupDiscount_isCappedAtMenuPrice(
        int effectivePrice, int totalOptionPrice, int totalPersonalCupDiscount, int expected
    ) {
        OrderLineOptionAmounts amounts = new OrderLineOptionAmounts(totalOptionPrice, 0, totalPersonalCupDiscount);

        assertThat(amounts.applicablePersonalCupDiscount(effectivePrice)).isEqualTo(expected);
    }

    @Test
    @DisplayName("메뉴 금액이 정수 범위를 넘으면 ArithmeticException을 던진다")
    void applicablePersonalCupDiscount_throwsOnOverflow() {
        OrderLineOptionAmounts amounts = new OrderLineOptionAmounts(1, 0, 300);

        assertThatThrownBy(() -> amounts.applicablePersonalCupDiscount(Integer.MAX_VALUE))
            .isInstanceOf(ArithmeticException.class);
    }
}
