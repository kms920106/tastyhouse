package com.tastyhouse.application.member.service;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberGender;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.domain.member.vo.MemberId;
import com.tastyhouse.domain.shared.vo.PhoneNumber;
import com.tastyhouse.application.member.port.in.MemberPersonalInfoUpdateCommand;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;
import com.tastyhouse.application.member.port.out.write.MemberSavePort;
import com.tastyhouse.application.shared.exception.ApplicationException;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.application.shared.port.out.UniqueConstraintConflictException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MemberPersonalInfoUpdateServiceTest {

    private static final MemberId MEMBER_ID = MemberId.of(7L);
    private static final String CURRENT_PHONE_NUMBER = "01900000001";
    private static final String NEW_PHONE_NUMBER = "01900000002";

    private MemberLoadPort memberLoadPort;
    private MemberSavePort memberSavePort;
    private MemberPersonalInfoUpdateService service;
    private Member member;

    @BeforeEach
    void setUp() {
        memberLoadPort = mock(MemberLoadPort.class);
        memberSavePort = mock(MemberSavePort.class);
        service = new MemberPersonalInfoUpdateService(memberLoadPort, memberSavePort);
        member = Member.reconstitute(
            MEMBER_ID.value(), "phone@example.com", "encoded", "번호회원", "이전이름", 19900101, MemberGender.MALE,
            new PhoneNumber(CURRENT_PHONE_NUMBER), null, null, null, false, false, false, MemberStatus.ACTIVE, null, null
        );
        when(memberLoadPort.findByIdForUpdate(MEMBER_ID)).thenReturn(Optional.of(member));
    }

    @Test
    @DisplayName("다른 회원이 쓰는 번호로 바꾸면 저장하지 않고 MEMBER_PHONE_ALREADY_REGISTERED다")
    void rejectsPhoneNumberOfOtherMember() {
        when(memberLoadPort.existsByPhoneNumberAndStatusNot(NEW_PHONE_NUMBER, MemberStatus.DELETED)).thenReturn(true);

        assertPhoneConflict(NEW_PHONE_NUMBER);
        verify(memberSavePort, never()).saveImmediately(any());
    }

    @Test
    @DisplayName("조회를 통과했어도 저장이 번호 제약과 충돌하면 MEMBER_PHONE_ALREADY_REGISTERED다")
    void translatesSaveConflict() {
        when(memberSavePort.saveImmediately(any()))
            .thenThrow(new UniqueConstraintConflictException("번호 충돌", new IllegalStateException()));

        assertPhoneConflict(NEW_PHONE_NUMBER);
    }

    @Test
    @DisplayName("쓰지 않는 번호로 바꾸면 새 번호로 저장한다")
    void savesUnusedPhoneNumber() {
        service.updatePersonalInfo(command(NEW_PHONE_NUMBER));

        assertThat(member.getPhoneNumber().value()).isEqualTo(NEW_PHONE_NUMBER);
        verify(memberSavePort).saveImmediately(member);
    }

    @Test
    @DisplayName("자기 번호를 그대로 보내면 중복 조회 없이 저장한다")
    void savesWithoutCheckWhenPhoneNumberIsUnchanged() {
        service.updatePersonalInfo(command(CURRENT_PHONE_NUMBER));

        assertSavedWithoutCheck();
    }

    @Test
    @DisplayName("번호를 보내지 않으면 중복 조회 없이 저장하고 번호는 그대로다")
    void savesWithoutCheckWhenPhoneNumberIsAbsent() {
        service.updatePersonalInfo(command(null));

        assertSavedWithoutCheck();
    }

    private void assertSavedWithoutCheck() {
        verify(memberLoadPort, never()).existsByPhoneNumberAndStatusNot(any(), any());
        verify(memberSavePort).saveImmediately(member);
        assertThat(member.getPhoneNumber().value()).isEqualTo(CURRENT_PHONE_NUMBER);
    }

    private void assertPhoneConflict(String phoneNumber) {
        assertThatThrownBy(() -> service.updatePersonalInfo(command(phoneNumber)))
            .isInstanceOfSatisfying(ApplicationException.class,
                e -> assertThat(e.getErrorCode()).isEqualTo(WebErrorCode.MEMBER_PHONE_ALREADY_REGISTERED));
    }

    private static MemberPersonalInfoUpdateCommand command(String phoneNumber) {
        return new MemberPersonalInfoUpdateCommand(
            MEMBER_ID.value(), "새이름", phoneNumber, 19900101, "MALE", false, false, false);
    }
}
