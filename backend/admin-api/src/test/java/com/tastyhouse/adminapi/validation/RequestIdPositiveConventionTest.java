package com.tastyhouse.adminapi.validation;

import java.lang.reflect.AnnotatedParameterizedType;
import java.lang.reflect.AnnotatedType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.RegexPatternTypeFilter;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdPositiveConventionTest {

    private static final String BASE_PACKAGE = "com.tastyhouse.adminapi";
    private static final int MINIMUM_TARGET_COUNT = 50;

    @Test
    @DisplayName("admin-api 요청 record의 ID 필드는 모두 @Positive로 0 이하를 거절한다")
    void requestIdsUsePositive() {
        List<RecordComponent> targets = requestIdComponents();

        assertThat(targets)
            .as("스캔이 깨져 대상을 못 찾으면 규칙이 검사되지 않는다")
            .hasSizeGreaterThanOrEqualTo(MINIMUM_TARGET_COUNT);
        assertThat(targets.stream().filter(component -> !hasPositive(component)).map(RequestIdPositiveConventionTest::describe))
            .as("Request의 ID 필드는 @Positive를, ID 목록은 List<@Positive Long>을 쓴다(backend/docs/conventions/api-layer.md)")
            .isEmpty();
    }

    private static List<RecordComponent> requestIdComponents() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new RegexPatternTypeFilter(Pattern.compile(".*Request")));
        return scanner.findCandidateComponents(BASE_PACKAGE).stream()
            .<Class<?>>map(candidate -> loadClass(candidate.getBeanClassName()))
            .filter(Class::isRecord)
            .flatMap(type -> Arrays.stream(type.getRecordComponents()))
            .filter(component -> isSingleId(component) || isIdList(component))
            .toList();
    }

    private static boolean isSingleId(RecordComponent component) {
        String name = component.getName();
        return component.getType() == Long.class && (name.equals("id") || name.endsWith("Id"));
    }

    private static boolean isIdList(RecordComponent component) {
        return component.getName().endsWith("Ids")
            && component.getGenericType() instanceof ParameterizedType type
            && type.getRawType() == List.class
            && type.getActualTypeArguments()[0] == Long.class;
    }

    private static boolean hasPositive(RecordComponent component) {
        AnnotatedType target = component.getAnnotatedType();
        if (target instanceof AnnotatedParameterizedType listType) {
            target = listType.getAnnotatedActualTypeArguments()[0];
        }
        return target.isAnnotationPresent(Positive.class);
    }

    private static String describe(RecordComponent component) {
        return component.getDeclaringRecord().getSimpleName() + "." + component.getName();
    }

    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }
}
