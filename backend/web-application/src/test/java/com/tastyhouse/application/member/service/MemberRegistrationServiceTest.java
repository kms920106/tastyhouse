package com.tastyhouse.application.member.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.event.MemberRegisteredEvent;
import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberGender;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.shared.vo.PhoneNumber;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.member.port.out.write.MemberSavePort;
import com.tastyhouse.application.member.referral.service.ReferralRegistrationService;
import com.tastyhouse.application.shared.event.DomainEventPublisher;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;
import com.tastyhouse.application.shared.port.out.UsernameConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemberRegistrationServiceTest {

    private static final String PHONE_NUMBER = "01900000001";

    private MemberLoadPort memberLoadPort;
    private MemberSavePort memberSavePort;
    private DomainEventPublisher domainEventPublisher;
    private MemberRegistrationService service;

    @BeforeEach
    void setUp() {
        memberLoadPort = mock(MemberLoadPort.class);
        memberSavePort = mock(MemberSavePort.class);
        domainEventPublisher = mock(DomainEventPublisher.class);
        service = new MemberRegistrationService(
            memberLoadPort, memberSavePort, mock(ReferralRegistrationService.class), domainEventPublisher
        );
    }

    @Test
    @DisplayName("일반 가입: 이미 쓰는 번호면 저장하지 않고 MEMBER_PHONE_ALREADY_REGISTERED다")
    void signUpRejectsRegisteredPhoneNumber() {
        givenPhoneNumberInUse();

        assertPhoneConflict(this::signUp);
        verify(memberSavePort, never()).saveImmediately(any());
    }

    @Test
    @DisplayName("일반 가입: 조회를 통과했어도 저장이 번호 제약과 충돌하면 MEMBER_PHONE_ALREADY_REGISTERED이고 가입 이벤트를 발행하지 않는다")
    void signUpTranslatesSaveConflict() {
        givenSaveConflict();

        assertPhoneConflict(this::signUp);
        verify(domainEventPublisher, never()).publish(any());
    }

    @Test
    @DisplayName("일반 가입: 쓰지 않는 번호면 저장하고 회원 id를 돌려준다")
    void signUpSavesMember() {
        givenSaved();

        assertThat(signUp()).isEqualTo(7L);
        verify(domainEventPublisher).publish(any(MemberRegisteredEvent.class));
    }

    @Test
    @DisplayName("소셜 가입: 이미 쓰는 번호면 저장하지 않고 MEMBER_PHONE_ALREADY_REGISTERED다")
    void signUpSocialRejectsRegisteredPhoneNumber() {
        givenPhoneNumberInUse();

        assertPhoneConflict(() -> signUpSocial(PHONE_NUMBER));
        verify(memberSavePort, never()).saveImmediately(any());
    }

    @Test
    @DisplayName("소셜 가입: 조회를 통과했어도 저장이 번호 제약과 충돌하면 MEMBER_PHONE_ALREADY_REGISTERED이고 가입 이벤트를 발행하지 않는다")
    void signUpSocialTranslatesSaveConflict() {
        givenSaveConflict();

        assertPhoneConflict(() -> signUpSocial(PHONE_NUMBER));
        verify(domainEventPublisher, never()).publish(any());
    }

    @Test
    @DisplayName("소셜 가입: 쓰지 않는 번호면 저장하고 회원을 돌려준다")
    void signUpSocialSavesMember() {
        Member saved = givenSaved();

        assertThat(signUpSocial(PHONE_NUMBER)).isSameAs(saved);
        verify(domainEventPublisher).publish(any(MemberRegisteredEvent.class));
    }

    @Test
    @DisplayName("소셜 가입: 번호가 null이면 중복 조회를 하지 않고 저장으로 넘어간다")
    void signUpSocialSkipsCheckWithoutPhoneNumber() {
        givenSaved();

        signUpSocial(null);

        verify(memberLoadPort, never()).existsByPhoneNumberAndStatusNot(any(), any());
        verify(memberSavePort).saveImmediately(any());
    }

    @Test
    @DisplayName("소셜 가입: 이미 쓰는 아이디면 저장하지 않고 MEMBER_USERNAME_DUPLICATED다")
    void signUpSocialRejectsRegisteredUsername() {
        when(memberLoadPort.existsByUsername("phone@example.com")).thenReturn(true);

        assertRejected(() -> signUpSocial(PHONE_NUMBER), WebErrorCode.MEMBER_USERNAME_DUPLICATED);
        verify(memberSavePort, never()).saveImmediately(any());
    }

    @Test
    @DisplayName("소셜 가입: 이미 쓰는 닉네임이면 저장하지 않고 MEMBER_NICKNAME_DUPLICATED다")
    void signUpSocialRejectsRegisteredNickname() {
        when(memberLoadPort.existsByNickname("번호회원")).thenReturn(true);

        assertRejected(() -> signUpSocial(PHONE_NUMBER), WebErrorCode.MEMBER_NICKNAME_DUPLICATED);
        verify(memberSavePort, never()).saveImmediately(any());
    }

    @Test
    @DisplayName("일반 가입: 조회를 통과했어도 저장이 아이디 제약과 충돌하면 MEMBER_USERNAME_DUPLICATED이고 가입 이벤트를 발행하지 않는다")
    void signUpTranslatesUsernameSaveConflict() {
        givenUsernameSaveConflict();

        assertRejected(this::signUp, WebErrorCode.MEMBER_USERNAME_DUPLICATED);
        verify(domainEventPublisher, never()).publish(any());
    }

    @Test
    @DisplayName("소셜 가입: 조회를 통과했어도 저장이 아이디 제약과 충돌하면 MEMBER_USERNAME_DUPLICATED이고 가입 이벤트를 발행하지 않는다")
    void signUpSocialTranslatesUsernameSaveConflict() {
        givenUsernameSaveConflict();

        assertRejected(() -> signUpSocial(PHONE_NUMBER), WebErrorCode.MEMBER_USERNAME_DUPLICATED);
        verify(domainEventPublisher, never()).publish(any());
    }

    private void givenPhoneNumberInUse() {
        when(memberLoadPort.existsByPhoneNumberAndStatusNot(PHONE_NUMBER, MemberStatus.DELETED)).thenReturn(true);
    }

    private void givenSaveConflict() {
        when(memberSavePort.saveImmediately(any()))
            .thenThrow(new UniqueConstraintConflictException("번호 충돌", new IllegalStateException()));
    }

    private void givenUsernameSaveConflict() {
        when(memberSavePort.saveImmediately(any()))
            .thenThrow(new UsernameConflictException("아이디 충돌", new IllegalStateException()));
    }

    private Member givenSaved() {
        Member saved = Member.reconstitute(
            7L, "phone@example.com", "encoded", "번호회원", "번호시험", 19900101, MemberGender.MALE,
            new PhoneNumber(PHONE_NUMBER), null, null, null, false, false, false, MemberStatus.ACTIVE, null, null
        );
        when(memberSavePort.saveImmediately(any())).thenReturn(saved);
        return saved;
    }

    private Long signUp() {
        return service.signUp(
            "phone@example.com", "encoded", "번호회원", "번호시험", MemberGender.MALE, 19900101, PHONE_NUMBER,
            false, false, false, null
        );
    }

    private Member signUpSocial(String phoneNumber) {
        return service.signUpSocial(
            "phone@example.com", "번호회원", "번호시험", MemberGender.MALE, 19900101, phoneNumber,
            false, false, false, null
        );
    }

    private static void assertPhoneConflict(Runnable signUp) {
        assertRejected(signUp, WebErrorCode.MEMBER_PHONE_ALREADY_REGISTERED);
    }

    private static void assertRejected(Runnable signUp, WebErrorCode expected) {
        assertThatThrownBy(signUp::run)
            .isInstanceOfSatisfying(ApplicationException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(expected));
    }
}
