package com.tastyhouse.logging;

import java.util.List;
import java.util.Map;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import static org.assertj.core.api.Assertions.assertThat;

class SensitiveFieldMaskerTest {

    private final SensitiveFieldMasker masker = new SensitiveFieldMasker(new ObjectMapper());

    record LoginRequest(String username, String password) {
    }

    record TokenHolder(String name, LoginRequest login, List<LoginRequest> history) {
    }

    @Test
    @DisplayName("최상위 민감 필드를 *** 로 바꾸고 나머지 필드는 그대로 둔다")
    void masksTopLevelField() {
        String masked = masker.mask(new LoginRequest("tasty", "secret-pw"));

        assertThat(masked).isEqualTo("{\"username\":\"tasty\",\"password\":\"***\"}");
    }

    @Test
    @DisplayName("중첩 객체와 배열 원소 안의 민감 필드도 마스킹한다")
    void masksNestedObjectsAndArrayElements() {
        TokenHolder holder = new TokenHolder(
            "holder",
            new LoginRequest("a", "pw-a"),
            List.of(new LoginRequest("b", "pw-b"), new LoginRequest("c", "pw-c"))
        );

        String masked = masker.mask(holder);

        assertThat(masked).doesNotContain("pw-a", "pw-b", "pw-c");
        assertThat(masked).contains("\"name\":\"holder\"", "\"username\":\"b\"");
    }

    @Test
    @DisplayName("최상위가 배열이어도 원소마다 마스킹한다")
    void masksTopLevelArray() {
        String masked = masker.mask(List.of(Map.of("accessToken", "token-1")));

        assertThat(masked).isEqualTo("[{\"accessToken\":\"***\"}]");
    }

    @Test
    @DisplayName("null은 문자열 null로 기록한다")
    void masksNullAsLiteral() {
        assertThat(masker.mask(null)).isEqualTo("null");
    }

    @Test
    @DisplayName("접미사 규칙에 걸리는 필드는 모두 마스킹한다")
    void masksFieldsMatchingSensitiveSuffixes() {
        Map<String, String> target = Map.of(
            "refreshToken", "v1",
            "verifyToken", "v2",
            "ordererPhone", "v3",
            "reserverEmail", "v4",
            "newPasswordConfirm", "v5",
            "virtualAccountNumber", "v6"
        );

        String masked = masker.mask(target);

        assertThat(masked).doesNotContain("v1", "v2", "v3", "v4", "v5", "v6");
        assertThat(masked).contains(
            "\"refreshToken\":\"***\"",
            "\"verifyToken\":\"***\"",
            "\"ordererPhone\":\"***\"",
            "\"reserverEmail\":\"***\"",
            "\"newPasswordConfirm\":\"***\"",
            "\"virtualAccountNumber\":\"***\""
        );
    }

    @Test
    @DisplayName("정확 일치 집합의 필드를 마스킹한다")
    void masksExactSensitiveFields() {
        String masked = masker.mask(Map.of("paymentKey", "pk-raw", "code", "code-raw", "cvv", "cvv-raw"));

        assertThat(masked).doesNotContain("pk-raw", "code-raw", "cvv-raw");
        assertThat(masked).contains("\"paymentKey\":\"***\"", "\"code\":\"***\"", "\"cvv\":\"***\"");
    }

    @Test
    @DisplayName("접미사가 다른 비민감 필드는 원래 값을 유지한다")
    void keepsNonSensitiveFields() {
        String masked = masker.mask(Map.of("username", "tasty", "tokenType", "Bearer", "emailVerified", true));

        assertThat(masked).contains("\"username\":\"tasty\"", "\"tokenType\":\"Bearer\"", "\"emailVerified\":true");
    }

    @Test
    @DisplayName("maskJson은 JSON 문자열의 민감 필드를 마스킹한다")
    void maskJsonMasksSensitiveField() {
        assertThat(masker.maskJson("{\"password\":\"pw\"}")).isEqualTo("{\"password\":\"***\"}");
    }

    @Test
    @DisplayName("maskJson은 중첩 객체와 배열 안의 민감 필드도 마스킹한다")
    void maskJsonMasksNestedArrays() {
        String masked = masker.maskJson("{\"data\":[{\"accessToken\":\"t\"}]}");

        assertThat(masked).isEqualTo("{\"data\":[{\"accessToken\":\"***\"}]}");
    }

    @Test
    @DisplayName("maskJson은 파싱에 실패하면 원문 대신 생략 문구를 돌려준다")
    void maskJsonHidesUnparsableBody() {
        String masked = masker.maskJson("not-json{");

        assertThat(masked).isEqualTo("[마스킹 실패: 본문 생략]");
        assertThat(masked).doesNotContain("not-json");
    }

    @Test
    @DisplayName("maskJson 파싱 실패 로그에 원문 토큰을 남기지 않는다")
    void maskJsonFailureLogHidesRawToken() {
        Logger logger = (Logger) LoggerFactory.getLogger(SensitiveFieldMasker.class);
        Level originalLevel = logger.getLevel();
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        logger.setLevel(Level.DEBUG);
        try {
            masker.maskJson("{\"password\":secret123}");

            assertThat(appender.list).isNotEmpty();
            assertThat(appender.list).noneMatch(event -> event.getFormattedMessage().contains("secret123"));
        } finally {
            logger.detachAppender(appender);
            logger.setLevel(originalLevel);
        }
    }
}
