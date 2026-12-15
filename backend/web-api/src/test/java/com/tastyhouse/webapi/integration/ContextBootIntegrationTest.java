package com.tastyhouse.webapi.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ContextBootIntegrationTest extends IntegrationTestSupport {

    private static final String PROTECTED_PATH = "/api/orders/v1";

    @Test
    @DisplayName("S1 Testcontainers MySQL·Redis 위에서 web-api 컨텍스트가 schema.sql로 기동되고 MockMvc가 주입된다")
    void contextBootsOnContainers() {
        assertThat(mockMvc).isNotNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_name = 'ORDERS'", Integer.class))
            .isEqualTo(1);
    }

    @Test
    @DisplayName("S2 토큰 없이 보호 경로를 호출하면 401이다")
    void protectedPathWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(PROTECTED_PATH))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("S3 web provider로 발급한 회원 토큰으로 같은 경로를 호출하면 401이 아니라 200이다")
    void protectedPathWithMemberTokenIsOk() throws Exception {
        int status = mockMvc.perform(get(PROTECTED_PATH)
                .param("page", "0")
                .param("size", "10")
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(1L))))
            .andReturn()
            .getResponse()
            .getStatus();

        assertThat(status).isEqualTo(200);
    }
}
