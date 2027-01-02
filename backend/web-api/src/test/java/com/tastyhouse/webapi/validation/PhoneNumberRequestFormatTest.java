package com.tastyhouse.webapi.validation;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.stream.Stream;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.tastyhouse.webapi.auth.adapter.in.web.request.SignUpRequest;
import com.tastyhouse.webapi.auth.adapter.in.web.request.SocialSignUpRequest;
import com.tastyhouse.webapi.member.adapter.in.web.request.PhoneAvailabilityRequest;
import com.tastyhouse.webapi.member.adapter.in.web.request.UpdatePersonalInfoRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class PhoneNumberRequestFormatTest {

    private static final List<Class<?>> REQUEST_TYPES = List.of(
        SignUpRequest.class, SocialSignUpRequest.class, UpdatePersonalInfoRequest.class, PhoneAvailabilityRequest.class
    );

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
    @DisplayName("휴대폰번호가 없으면 가입·가입 가능 여부 조회는 필수 입력 위반으로 거절하고, 개인정보 수정은 통과한다")
    void allowsMissingPhoneNumberOnlyOnUpdate() {
        assertThat(violatedConstraints(SignUpRequest.class, "phoneNumber", null)).isEqualTo(List.of(NotNull.class));
        assertThat(violatedConstraints(SocialSignUpRequest.class, "phoneNumber", null)).isEqualTo(List.of(NotNull.class));
        assertThat(violatedConstraints(PhoneAvailabilityRequest.class, "phoneNumber", null)).isEqualTo(List.of(NotBlank.class));
        assertThat(violatedConstraints(UpdatePersonalInfoRequest.class, "phoneNumber", null)).isEmpty();
    }

    @ParameterizedTest(name = "{0} \"{1}\"")
    @MethodSource("malformedPhoneNumbers")
    @DisplayName("01로 시작하는 10~11자리 숫자가 아니면 형식 위반으로 거절한다")
    void rejectsMalformedPhoneNumber(Class<?> requestType, String phoneNumber) {
        assertThat(violatedConstraints(requestType, "phoneNumber", phoneNumber)).contains(Pattern.class);
    }

    @ParameterizedTest(name = "{0} \"{1}\"")
    @MethodSource("mobilePhoneNumbers")
    @DisplayName("01로 시작하는 10~11자리 숫자는 통과한다")
    void acceptsMobilePhoneNumber(Class<?> requestType, String phoneNumber) {
        assertThat(violatedConstraints(requestType, "phoneNumber", phoneNumber)).isEmpty();
    }

    private static Stream<Arguments> malformedPhoneNumbers() {
        return combine("0212345678", "", "010-1234-5678", "010123456789");
    }

    private static Stream<Arguments> mobilePhoneNumbers() {
        return combine("01012345678", "0111234567");
    }

    private static Stream<Arguments> combine(String... phoneNumbers) {
        return REQUEST_TYPES.stream()
            .flatMap(requestType -> Stream.of(phoneNumbers).map(phoneNumber -> arguments(requestType, phoneNumber)));
    }

    private static List<Class<? extends Annotation>> violatedConstraints(Class<?> requestType, String field, String value) {
        return validator.validateValue(requestType, field, value).stream()
            .<Class<? extends Annotation>>map(violation ->
                violation.getConstraintDescriptor().getAnnotation().annotationType())
            .toList();
    }
}
