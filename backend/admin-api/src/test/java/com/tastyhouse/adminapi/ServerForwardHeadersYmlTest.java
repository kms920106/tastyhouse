package com.tastyhouse.adminapi;

import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class ServerForwardHeadersYmlTest {

    private final Properties properties = load();

    @Test
    @DisplayName("클라이언트 IP 판정을 Tomcat RemoteIpValve에 맡기도록 forward-headers-strategy가 native다")
    void forwardHeadersStrategyIsNative() {
        assertThat(properties.getProperty("server.forward-headers-strategy")).isEqualTo("native");
    }

    @Test
    @DisplayName("추가 신뢰 프록시는 TRUSTED_PROXIES 환경변수로 받고 기본값은 비어 있다")
    void trustedProxiesComeFromEnvironment() {
        assertThat(properties.getProperty("server.tomcat.remoteip.trusted-proxies")).isEqualTo("${TRUSTED_PROXIES:}");
    }

    private static Properties load() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application.yml"));
        return factory.getObject();
    }
}
