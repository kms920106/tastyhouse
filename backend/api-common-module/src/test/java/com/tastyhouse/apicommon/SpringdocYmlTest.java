package com.tastyhouse.apicommon;

import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class SpringdocYmlTest {

    private final Properties properties = load();

    @Test
    @DisplayName("API 문서는 SPRINGDOC_ENABLED 환경변수로 켜고 기본값은 꺼짐이다")
    void apiDocsAreOptIn() {
        assertThat(properties.getProperty("springdoc.api-docs.enabled")).isEqualTo("${SPRINGDOC_ENABLED:false}");
    }

    @Test
    @DisplayName("Swagger UI는 SPRINGDOC_ENABLED 환경변수로 켜고 기본값은 꺼짐이다")
    void swaggerUiIsOptIn() {
        assertThat(properties.getProperty("springdoc.swagger-ui.enabled")).isEqualTo("${SPRINGDOC_ENABLED:false}");
    }

    private static Properties load() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application-api-common.yml"));
        return factory.getObject();
    }
}
