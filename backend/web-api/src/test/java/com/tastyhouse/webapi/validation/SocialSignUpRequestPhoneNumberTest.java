package com.tastyhouse.webapi.validation;

import java.lang.annotation.Annotation;
import java.util.List;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.tastyhouse.webapi.auth.adapter.in.web.request.SocialSignUpRequest;

import static org.assertj.core.api.Assertions.assertThat;

class SocialSignUpRequestPhoneNumberTest {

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

    @Test
    @DisplayName("휴대폰번호가 없으면 필수 입력 위반 1건으로 거절한다")
    void rejectsMissingPhoneNumber() {
        assertThat(violatedConstraints(null)).isEqualTo(List.of(NotNull.class));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"0212345678", "", "010-1234-5678", "010123456789"})
    @DisplayName("01로 시작하는 10~11자리 숫자가 아니면 형식 위반 1건으로 거절한다")
    void rejectsMalformedPhoneNumber(String phoneNumber) {
        assertThat(violatedConstraints(phoneNumber)).isEqualTo(List.of(Pattern.class));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"01012345678", "0111234567"})
    @DisplayName("01로 시작하는 10~11자리 숫자는 통과한다")
    void acceptsMobilePhoneNumber(String phoneNumber) {
        assertThat(violatedConstraints(phoneNumber)).isEmpty();
    }

    private static List<Class<? extends Annotation>> violatedConstraints(String phoneNumber) {
        return validator.validateValue(SocialSignUpRequest.class, "phoneNumber", phoneNumber).stream()
            .<Class<? extends Annotation>>map(violation ->
                violation.getConstraintDescriptor().getAnnotation().annotationType())
            .toList();
    }
}
