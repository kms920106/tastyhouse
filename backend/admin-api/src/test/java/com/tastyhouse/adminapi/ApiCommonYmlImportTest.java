package com.tastyhouse.adminapi;

import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class ApiCommonYmlImportTest {

    private final Properties properties = load();

    @Test
    @DisplayName("springdoc 스위치를 담은 application-api-common.yml을 import한다")
    void importsApiCommonYml() {
        assertThat(properties.stringPropertyNames())
            .filteredOn(name -> name.startsWith("spring.config.import["))
            .extracting(properties::getProperty)
            .contains("classpath:application-api-common.yml");
    }

    private static Properties load() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application.yml"));
        return factory.getObject();
    }
}
