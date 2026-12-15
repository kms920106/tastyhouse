package com.tastyhouse.webapi.config.security;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import static com.tastyhouse.webapi.config.security.PublicPaths.AUTHENTICATED_OVERRIDES;
import static com.tastyhouse.webapi.config.security.PublicPaths.GET_PATTERNS;
import static com.tastyhouse.webapi.config.security.PublicPaths.PATTERNS;
import static com.tastyhouse.webapi.config.security.PublicPaths.POST_PATTERNS;
import static org.assertj.core.api.Assertions.assertThat;

class PublicPathsTest {

    private static final AntPathMatcher MATCHER = new AntPathMatcher();

    private static final List<String> NON_GET_PUBLIC_PREFIXES = List.of(
        "/api/auth/",
        "/api/mail-verifications/",
        "/api/sms-verifications/",
        "/api/partnership-requests/"
    );

    private static final List<Mapping> MAPPINGS = scanMappings();

    @Test
    @DisplayName("컨트롤러 스캔이 공개·비공개 대표 매핑을 모두 수집한다")
    void mappingsAreScanned() {
        assertThat(MAPPINGS).contains(
            new Mapping("POST", "/api/reviews/v1"),
            new Mapping("GET", "/api/members/v1/1/profile"),
            new Mapping("GET", "/api/members/v1/me/profile"),
            new Mapping("POST", "/api/products/v1/batch")
        );
    }

    @Test
    @DisplayName("GET이 아닌 공개 매핑은 인증·본인확인·제휴 문의 경로와 장바구니 일괄 조회뿐이다")
    void nonGetPublicMappingsAreAllowListed() {
        List<Mapping> violations = MAPPINGS.stream()
            .filter(mapping -> !"GET".equals(mapping.method()))
            .filter(mapping -> isPublic(mapping.method(), mapping.path()))
            .filter(mapping -> NON_GET_PUBLIC_PREFIXES.stream().noneMatch(mapping.path()::startsWith))
            .filter(mapping -> !"/api/products/v1/batch".equals(mapping.path()))
            .toList();

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("/me 경로의 매핑은 어떤 메서드로도 공개되지 않는다")
    void meMappingsAreNeverPublic() {
        List<Mapping> violations = MAPPINGS.stream()
            .filter(mapping -> mapping.path().contains("/me/") || mapping.path().endsWith("/me"))
            .filter(mapping -> isPublic(mapping.method(), mapping.path()))
            .toList();

        assertThat(violations).isEmpty();
    }

    @Test
    @DisplayName("익명 조회가 필요한 대표 경로는 공개다")
    void representativeReadPathsArePublic() {
        assertThat(isPublic("GET", "/api/reviews/v1/best")).isTrue();
        assertThat(isPublic("GET", "/api/reviews/v1/1")).isTrue();
        assertThat(isPublic("GET", "/api/members/v1/1/profile")).isTrue();
        assertThat(isPublic("GET", "/api/shops/v1/1/bookmark")).isTrue();
        assertThat(isPublic("POST", "/api/products/v1/batch")).isTrue();
    }

    @Test
    @DisplayName("본인 전용 조회와 쓰기 경로는 공개가 아니다")
    void ownerOnlyPathsAreNotPublic() {
        assertThat(isPublic("GET", "/api/reviews/v1/write/order-items/1")).isFalse();
        assertThat(isPublic("GET", "/api/reviews/v1/1/blind")).isFalse();
        assertThat(isPublic("POST", "/api/reviews/v1/1/like")).isFalse();
        assertThat(isPublic("GET", "/api/members/v1/me/profile")).isFalse();
    }

    private static boolean isPublic(String method, String path) {
        if (matchesAny(AUTHENTICATED_OVERRIDES, path)) {
            return false;
        }
        if (matchesAny(PATTERNS, path)) {
            return true;
        }
        if ("GET".equals(method) && matchesAny(GET_PATTERNS, path)) {
            return true;
        }
        return "POST".equals(method) && matchesAny(POST_PATTERNS, path);
    }

    private static boolean matchesAny(String[] patterns, String path) {
        return Arrays.stream(patterns).anyMatch(pattern -> MATCHER.match(pattern, path));
    }

    private static List<Mapping> scanMappings() {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Mapping> mappings = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.tastyhouse.webapi")) {
            Class<?> controller = loadClass(candidate.getBeanClassName());
            RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
            String[] prefixes = classMapping == null || classMapping.path().length == 0
                ? new String[] {""}
                : classMapping.path();
            for (Method method : controller.getDeclaredMethods()) {
                RequestMapping methodMapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (methodMapping == null) {
                    continue;
                }
                String[] suffixes = methodMapping.path().length == 0 ? new String[] {""} : methodMapping.path();
                RequestMethod[] requestMethods = methodMapping.method().length == 0
                    ? RequestMethod.values()
                    : methodMapping.method();
                for (RequestMethod requestMethod : requestMethods) {
                    for (String prefix : prefixes) {
                        for (String suffix : suffixes) {
                            String path = (prefix + suffix).replaceAll("\\{[^}]+}", "1");
                            mappings.add(new Mapping(requestMethod.name(), path));
                        }
                    }
                }
            }
        }
        return mappings;
    }

    private static Class<?> loadClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private record Mapping(String method, String path) {
    }
}
