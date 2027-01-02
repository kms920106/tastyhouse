package com.tastyhouse.apicommon.identifier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ApiCommonIdentifierConfigTest {

    @Test
    @DisplayName("서블릿 웹 앱에서는 ID 검사 설정이 등록된다 (web·admin·ceo)")
    void identifierConfigRegisteredInServletContext() {
        new WebApplicationContextRunner()
            .withUserConfiguration(ApiCommonIdentifierConfig.class)
            .run(context -> assertThat(context).hasSingleBean(ApiCommonIdentifierConfig.class));
    }

    @Test
    @DisplayName("비-서블릿 앱에서는 ID 검사 설정이 등록되지 않는다 (batch-module)")
    void identifierConfigAbsentInNonServletContext() {
        new ApplicationContextRunner()
            .withUserConfiguration(ApiCommonIdentifierConfig.class)
            .run(context -> assertThat(context).doesNotHaveBean(ApiCommonIdentifierConfig.class));
    }
}
