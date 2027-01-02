package com.tastyhouse.webapi.validation;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;

import static org.assertj.core.api.Assertions.assertThat;

class PhoneNumberPatternConventionTest {

    private static final String BASE_PACKAGE = "com.tastyhouse.webapi";
    private static final String PHONE_NUMBER_COMPONENT = "phoneNumber";
    private static final String PHONE_NUMBER_REGEXP = "^01[0-9]{8,9}$";
    private static final int MINIMUM_TARGET_COUNT = 6;

    @Test
    @DisplayName("phoneNumber를 받는 web-api 요청 record는 모두 ^01[0-9]{8,9}$ 형식을 검사한다")
    void phoneNumberRequestsUseMobilePattern() {
        List<Class<?>> targets = phoneNumberRequests();

        assertThat(targets)
            .as("스캔이 깨져 대상을 못 찾으면 규칙이 검사되지 않는다")
            .hasSizeGreaterThanOrEqualTo(MINIMUM_TARGET_COUNT);
        assertThat(targets)
            .as("휴대폰번호 요청은 @Pattern(regexp = \"%s\")를 쓴다(backend/docs/conventions/api-layer.md)", PHONE_NUMBER_REGEXP)
            .allMatch(PhoneNumberPatternConventionTest::hasMobilePattern);
    }

    private static List<Class<?>> phoneNumberRequests() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile(".*Request")));
        return scanner.findCandidateComponents(BASE_PACKAGE).stream()
            .<Class<?>>map(candidate -> loadClass(candidate.getBeanClassName()))
            .filter(Class::isRecord)
            .filter(type -> Arrays.stream(type.getRecordComponents())
                .map(RecordComponent::getName)
                .anyMatch(PHONE_NUMBER_COMPONENT::equals))
            .toList();
    }

    private static boolean hasMobilePattern(Class<?> requestType) {
        try {
            jakarta.validation.constraints.Pattern pattern = requestType.getDeclaredField(PHONE_NUMBER_COMPONENT)
                .getAnnotation(jakarta.validation.constraints.Pattern.class);
            return pattern != null && PHONE_NUMBER_REGEXP.equals(pattern.regexp());
        } catch (NoSuchFieldException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
