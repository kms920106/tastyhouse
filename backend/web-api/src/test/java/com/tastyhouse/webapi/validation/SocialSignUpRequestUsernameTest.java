package com.tastyhouse.webapi.validation;

import java.lang.annotation.Annotation;
import java.util.List;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.tastyhouse.webapi.auth.adapter.in.web.request.SocialSignUpRequest;

import static org.assertj.core.api.Assertions.assertThat;

class SocialSignUpRequestUsernameTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void openValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"user", "user@", "user@example", "@example.com", "사용자@example.com"})
    @DisplayName("이메일 형식이 아닌 아이디는 형식 위반 1건으로 거절한다")
    void rejectsNonEmailUsername(String username) {
        assertThat(violatedConstraints(SocialSignUpRequest.class, "username", username)).isEqualTo(List.of(Pattern.class));
    }

    @Test
    @DisplayName("이메일 형식의 아이디는 통과한다")
    void acceptsEmailUsername() {
        assertThat(violatedConstraints(SocialSignUpRequest.class, "username", "user@example.com")).isEmpty();
    }

    private static List<Class<? extends Annotation>> violatedConstraints(Class<?> requestType, String field, String value) {
        return validator.validateValue(requestType, field, value).stream()
            .<Class<? extends Annotation>>map(violation ->
                violation.getConstraintDescriptor().getAnnotation().annotationType())
            .toList();
    }
}
