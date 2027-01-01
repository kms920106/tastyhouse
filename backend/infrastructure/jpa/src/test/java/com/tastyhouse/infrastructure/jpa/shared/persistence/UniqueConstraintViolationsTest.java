package com.tastyhouse.infrastructure.jpa.shared.persistence;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;

class UniqueConstraintViolationsTest {

    private static final String CONSTRAINT = "uk_member_phone_number_active";

    @Test
    @DisplayName("위반한 제약 이름이 같으면 참이다")
    void matchesSameName() {
        assertThat(UniqueConstraintViolations.isViolationOf(violationOf(CONSTRAINT), CONSTRAINT)).isTrue();
    }

    @Test
    @DisplayName("MySQL 8.0처럼 테이블명이 앞에 붙은 제약 이름도 참이다")
    void matchesTableQualifiedName() {
        assertThat(UniqueConstraintViolations.isViolationOf(violationOf("MEMBER." + CONSTRAINT), CONSTRAINT)).isTrue();
    }

    @Test
    @DisplayName("다른 제약이거나 이름 끝부분만 겹치면 거짓이다")
    void rejectsOtherConstraint() {
        assertThat(UniqueConstraintViolations.isViolationOf(violationOf("MEMBER.username"), CONSTRAINT)).isFalse();
        assertThat(UniqueConstraintViolations.isViolationOf(violationOf("MEMBER.old_" + CONSTRAINT), CONSTRAINT)).isFalse();
    }

    @Test
    @DisplayName("제약 이름을 알 수 없으면 거짓이다")
    void rejectsUnknownName() {
        assertThat(UniqueConstraintViolations.isViolationOf(violationOf(null), CONSTRAINT)).isFalse();
    }

    @Test
    @DisplayName("원인에 제약 위반 예외가 없으면 거짓이다")
    void rejectsWithoutConstraintViolationCause() {
        assertThat(UniqueConstraintViolations.isViolationOf(new DataIntegrityViolationException("원인 없음"), CONSTRAINT))
            .isFalse();
        assertThat(UniqueConstraintViolations.isViolationOf(
            new DataIntegrityViolationException("다른 원인", new IllegalStateException()), CONSTRAINT)).isFalse();
    }

    private static DataIntegrityViolationException violationOf(String constraintName) {
        return new DataIntegrityViolationException(
            "무결성 위반", new ConstraintViolationException("무결성 위반", new SQLException(), constraintName));
    }
}
