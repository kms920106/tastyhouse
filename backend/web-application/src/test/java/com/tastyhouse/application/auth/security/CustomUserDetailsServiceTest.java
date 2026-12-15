package com.tastyhouse.application.auth.security;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberStatus;
import com.tastyhouse.application.member.port.out.write.MemberLoadPort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomUserDetailsServiceTest {

    private static final String USERNAME = "tasty";

    private MemberLoadPort memberLoadPort;
    private CustomUserDetailsService service;

    @BeforeEach
    void setUp() {
        memberLoadPort = mock(MemberLoadPort.class);
        service = new CustomUserDetailsService(memberLoadPort);
    }

    @Test
    @DisplayName("탈퇴(DELETED) 회원은 없는 회원과 같은 UsernameNotFoundException으로 거부한다")
    void rejectsWithdrawnMember() {
        when(memberLoadPort.findByUsername(USERNAME)).thenReturn(Optional.of(member(MemberStatus.DELETED)));

        assertThatThrownBy(() -> service.loadUserByUsername(USERNAME))
            .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    @DisplayName("회원이 없으면 UsernameNotFoundException을 던진다")
    void rejectsMissingMember() {
        when(memberLoadPort.findByUsername(USERNAME)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.loadUserByUsername(USERNAME))
            .isInstanceOf(UsernameNotFoundException.class);
    }

    @ParameterizedTest
    @EnumSource(value = MemberStatus.class, names = {"ACTIVE", "SUSPENDED"})
    @DisplayName("ACTIVE·SUSPENDED 회원은 MemberUserDetails를 반환한다")
    void loadsActiveOrSuspendedMember(MemberStatus status) {
        when(memberLoadPort.findByUsername(USERNAME)).thenReturn(Optional.of(member(status)));

        UserDetails userDetails = service.loadUserByUsername(USERNAME);

        assertThat(userDetails).isInstanceOf(MemberUserDetails.class);
        assertThat(((MemberUserDetails) userDetails).getMemberId()).isEqualTo(7L);
        assertThat(userDetails.getUsername()).isEqualTo(USERNAME);
    }

    private static Member member(MemberStatus status) {
        return Member.reconstitute(
            7L, USERNAME, "encoded", "nick", "name", null, null, null,
            null, null, null, false, false, false, status, null, null
        );
    }
}
