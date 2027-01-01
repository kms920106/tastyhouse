package com.tastyhouse.webapi.validation;

import java.util.List;
import java.util.stream.Stream;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.tastyhouse.webapi.auth.adapter.in.web.request.SignUpRequest;
import com.tastyhouse.webapi.auth.adapter.in.web.request.SocialSignUpRequest;
import com.tastyhouse.webapi.review.adapter.in.web.request.ReviewCreateRequest;
import com.tastyhouse.webapi.review.adapter.in.web.request.ReviewUpdateRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class RequestStringLengthTest {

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

    @ParameterizedTest(name = "{0}.{1} 최대 {2}자")
    @MethodSource("limitedFields")
    @DisplayName("컬럼 길이까지는 통과하고 한 글자라도 넘으면 거절한다")
    void limitsToColumnLength(Class<?> requestType, String field, int max) {
        assertThat(sizeViolations(requestType, field, "a".repeat(max))).isZero();
        assertThat(sizeViolations(requestType, field, "a".repeat(max + 1))).isEqualTo(1);
    }

    @ParameterizedTest(name = "{0}.tags")
    @MethodSource("tagRequests")
    @DisplayName("태그는 항목마다 컬럼 길이를 검사한다")
    void limitsEachTagToColumnLength(Class<?> requestType) {
        String maxTag = "가".repeat(255);

        assertThat(sizeViolations(requestType, "tags", List.of(maxTag, maxTag))).isZero();
        assertThat(sizeViolations(requestType, "tags", List.of(maxTag, maxTag + "가"))).isEqualTo(1);
    }

    private static long sizeViolations(Class<?> requestType, String field, Object value) {
        return validator.validateValue(requestType, field, value).stream()
            .filter(violation -> violation.getConstraintDescriptor().getAnnotation() instanceof Size)
            .count();
    }

    private static Stream<Arguments> limitedFields() {
        return Stream.of(
            arguments(SignUpRequest.class, "username", 50),
            arguments(SocialSignUpRequest.class, "username", 50)
        );
    }

    private static Stream<Class<?>> tagRequests() {
        return Stream.of(ReviewCreateRequest.class, ReviewUpdateRequest.class);
    }
}
