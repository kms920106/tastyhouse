package com.tastyhouse.infrastructure.jpa.member.persistence;

import java.sql.SQLException;

import com.querydsl.jpa.impl.JPAQueryFactory;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberGender;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;
import com.tastyhouse.application.shared.port.out.UsernameConflictException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MemberPersistenceAdapterTest {

    private final MemberJpaRepository memberJpaRepository = mock(MemberJpaRepository.class);
    private final MemberPersistenceAdapter adapter =
        new MemberPersistenceAdapter(mock(JPAQueryFactory.class), memberJpaRepository);

    @Test
    @DisplayName("INSERT가 휴대폰 번호 제약을 위반하면 원인을 보존한 UniqueConstraintConflictException으로 번역한다")
    void translatesPhoneNumberViolationOnInsert() {
        DataIntegrityViolationException violation = violationOf("MEMBER.uk_member_phone_number_active");
        when(memberJpaRepository.save(any(MemberJpaEntity.class))).thenThrow(violation);

        assertThatThrownBy(() -> adapter.saveImmediately(newMember()))
            .isInstanceOf(UniqueConstraintConflictException.class)
            .hasCause(violation);
    }

    @Test
    @DisplayName("flush에서 드러난 휴대폰 번호 제약 위반도 UniqueConstraintConflictException으로 번역한다")
    void translatesPhoneNumberViolationOnFlush() {
        DataIntegrityViolationException violation = violationOf("MEMBER.uk_member_phone_number_active");
        when(memberJpaRepository.save(any(MemberJpaEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(violation).when(memberJpaRepository).flush();

        assertThatThrownBy(() -> adapter.saveImmediately(newMember()))
            .isInstanceOf(UniqueConstraintConflictException.class)
            .hasCause(violation);
    }

    @Test
    @DisplayName("아이디 제약 위반은 원인을 보존한 UsernameConflictException으로 번역한다")
    void translatesUsernameViolation() {
        DataIntegrityViolationException violation = violationOf("MEMBER.username");
        when(memberJpaRepository.save(any(MemberJpaEntity.class))).thenThrow(violation);

        assertThatThrownBy(() -> adapter.saveImmediately(newMember()))
            .isInstanceOf(UsernameConflictException.class)
            .hasCause(violation);
    }

    @Test
    @DisplayName("번호·아이디가 아닌 제약 위반은 번역하지 않고 원래 예외를 그대로 던진다")
    void rethrowsOtherViolation() {
        DataIntegrityViolationException violation = violationOf("MEMBER.uk_member_other");
        when(memberJpaRepository.save(any(MemberJpaEntity.class))).thenThrow(violation);

        assertThatThrownBy(() -> adapter.saveImmediately(newMember())).isSameAs(violation);
    }

    private static Member newMember() {
        return Member.of(
            "phone@example.com", "encoded", "번호회원", "번호시험", MemberGender.MALE, 19900101, "01900000001",
            false, false, false
        );
    }

    private static DataIntegrityViolationException violationOf(String constraintName) {
        return new DataIntegrityViolationException(
            "무결성 위반", new ConstraintViolationException("무결성 위반", new SQLException(), constraintName));
    }
}
