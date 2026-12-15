package com.tastyhouse.logging;

import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationLoggingYmlTest {

    private final Properties properties = load();

    @Test
    @DisplayName("바디 로그 레벨의 기본값은 INFO다")
    void bodyLogLevelDefaultsToInfo() {
        assertThat(properties.getProperty("logging.level.com.tastyhouse.logging"))
            .isEqualTo("${API_BODY_LOG_LEVEL:INFO}");
    }

    @Test
    @DisplayName("p6spy 로그 포맷의 기본값은 바인딩 값이 치환된 SQL을 쓰지 않는다")
    void p6spyDefaultFormatExcludesBoundValues() {
        String logFormat = properties.getProperty("decorator.datasource.p6spy.log-format");

        assertThat(logFormat).startsWith("${P6SPY_LOG_FORMAT:");
        String defaultFormat = logFormat.substring(logFormat.indexOf(':') + 1);
        assertThat(defaultFormat).doesNotContain("%(sql)", "%(sqlSingleLine)");
        assertThat(defaultFormat).contains("%(effectiveSqlSingleLine)");
    }

    private static Properties load() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application-logging.yml"));
        return factory.getObject();
    }
}
