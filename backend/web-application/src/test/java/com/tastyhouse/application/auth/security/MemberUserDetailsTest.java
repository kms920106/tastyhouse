package com.tastyhouse.application.auth.security;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.DelegatingPasswordEncoder;

import com.tastyhouse.domain.member.model.Member;
import com.tastyhouse.domain.member.model.MemberStatus;

import static org.assertj.core.api.Assertions.assertThat;

class MemberUserDetailsTest {

    private static final String FORMER_PLACEHOLDER = "SOCIAL_ONLY";

    @Test
    @DisplayName("비밀번호 없는 회원의 대체값은 인코더 접두사가 없고 만들 때마다 다르다")
    void usesFreshPlaceholderWithoutEncoderPrefix() {
        Member member = member(null);

        String first = userDetails(member).getPassword();
        String second = userDetails(member).getPassword();

        assertThat(first).isNotBlank().doesNotStartWith("{");
        assertThat(second).isNotEqualTo(first);
    }

    @Test
    @DisplayName("DelegatingPasswordEncoder로 바꿔도 공개된 옛 대체값으로 로그인할 수 없다")
    void rejectsFormerPlaceholderWithDelegatingEncoder() {
        DelegatingPasswordEncoder encoder =
            (DelegatingPasswordEncoder) PasswordEncoderFactories.createDelegatingPasswordEncoder();
        encoder.setDefaultPasswordEncoderForMatches(new BCryptPasswordEncoder());

        assertThat(encoder.matches(FORMER_PLACEHOLDER, userDetails(member(null)).getPassword())).isFalse();
    }

    @Test
    @DisplayName("BCryptPasswordEncoder에서도 옛 대체값으로 로그인할 수 없다")
    void rejectsFormerPlaceholderWithBcryptEncoder() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

        assertThat(encoder.matches(FORMER_PLACEHOLDER, userDetails(member(null)).getPassword())).isFalse();
    }

    @Test
    @DisplayName("비밀번호가 있는 회원은 저장된 값을 그대로 돌려준다")
    void keepsStoredPassword() {
        assertThat(userDetails(member("encoded")).getPassword()).isEqualTo("encoded");
    }

    private static MemberUserDetails userDetails(Member member) {
        return new MemberUserDetails(member, List.of());
    }

    private static Member member(String password) {
        return Member.reconstitute(
            7L, "tasty", password, "nick", "name", null, null, null,
            null, null, null, false, false, false, MemberStatus.ACTIVE, null, null
        );
    }
}
