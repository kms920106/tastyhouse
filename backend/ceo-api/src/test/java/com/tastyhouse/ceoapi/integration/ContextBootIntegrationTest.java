package com.tastyhouse.ceoapi.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ContextBootIntegrationTest extends IntegrationTestSupport {

    private static final String PROTECTED_PATH = "/api/shops/v1/1/reservations";

    @Test
    @DisplayName("S1 Testcontainers MySQL·Redis 위에서 ceo-api 컨텍스트가 schema.sql로 기동되고 시드 계정이 생성된다")
    void contextBootsOnContainers() {
        assertThat(mockMvc).isNotNull();
        assertThat(fixtures.seedAccountId()).isPositive();
    }

    @Test
    @DisplayName("S2 토큰 없이 보호 경로를 호출하면 401이다")
    void protectedPathWithoutTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(PROTECTED_PATH))
            .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("S3 ceo provider로 발급한 점주 토큰으로 같은 경로를 호출하면 401이 아니라 없는 가게의 404다")
    void protectedPathWithCeoTokenReachesServiceAsNotFound() throws Exception {
        int status = mockMvc.perform(get(PROTECTED_PATH)
                .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(fixtures.seedAccountId()))))
            .andReturn()
            .getResponse()
            .getStatus();

        assertThat(status).isEqualTo(404);
    }
}
