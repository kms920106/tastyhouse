package com.tastyhouse.domain.shared.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DayTypeTest {

    @Test
    @DisplayName("DAILY·WEEKDAY·WEEKEND·HOLIDAY는 요일 묶음 유형이다")
    void isGroup_trueForGroupTypes() {
        assertThat(DayType.DAILY.isGroup()).isTrue();
        assertThat(DayType.WEEKDAY.isGroup()).isTrue();
        assertThat(DayType.WEEKEND.isGroup()).isTrue();
        assertThat(DayType.HOLIDAY.isGroup()).isTrue();
    }

    @Test
    @DisplayName("월요일부터 일요일까지는 특정 요일 유형이라 묶음 유형이 아니다")
    void isGroup_falseForSpecificDays() {
        assertThat(DayType.MONDAY.isGroup()).isFalse();
        assertThat(DayType.TUESDAY.isGroup()).isFalse();
        assertThat(DayType.WEDNESDAY.isGroup()).isFalse();
        assertThat(DayType.THURSDAY.isGroup()).isFalse();
        assertThat(DayType.FRIDAY.isGroup()).isFalse();
        assertThat(DayType.SATURDAY.isGroup()).isFalse();
        assertThat(DayType.SUNDAY.isGroup()).isFalse();
    }
}
