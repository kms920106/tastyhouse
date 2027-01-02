package com.tastyhouse.apicommon.identifier;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(PositiveIdInterceptorTest.TestConfig.class)
class PositiveIdInterceptorTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    @DisplayName("아무 요청도 받지 않은 엔드포인트의 첫 요청이 0이어도 400으로 거절한다")
    void rejectsZeroOnFirstRequest() throws Exception {
        mockMvc.perform(get("/first-request/0"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("파라미터 'id'의 값 '0'이(가) 올바르지 않습니다."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc"})
    @DisplayName("경로 ID가 0 이하이거나 숫자가 아니면 같은 형식의 400을 errorCode 없이 돌려준다")
    void rejectsInvalidPathId(String id) throws Exception {
        mockMvc.perform(get("/tags/" + id))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("파라미터 'id'의 값 '" + id + "'이(가) 올바르지 않습니다."))
            .andExpect(jsonPath("$.errorCode").doesNotExist());
    }

    @Test
    @DisplayName("경로 ID가 1 이상이면 통과한다")
    void allowsPositivePathId() throws Exception {
        mockMvc.perform(get("/tags/1")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("애노테이션에 이름을 적은 경로 변수도 검사한다")
    void rejectsExplicitlyNamedPathId() throws Exception {
        mockMvc.perform(get("/named/0"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("파라미터 'tag-id'의 값 '0'이(가) 올바르지 않습니다."));
    }

    @Test
    @DisplayName("String 경로 변수와 ID가 아닌 Long 요청 파라미터는 0이어도 통과한다")
    void ignoresNonIdParameters() throws Exception {
        mockMvc.perform(get("/codes/0")).andExpect(status().isOk());
        mockMvc.perform(get("/search").param("amount", "0")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Long 요청 파라미터의 이름이 Id로 끝나면 0을 400으로 거절한다")
    void rejectsZeroRequestParamId() throws Exception {
        mockMvc.perform(get("/search").param("shopId", "0"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.detail").value("파라미터 'shopId'의 값 '0'이(가) 올바르지 않습니다."));
    }

    @Test
    @DisplayName("경로 ID를 받는 메서드의 본문 검증 오류는 그대로 INVALID_INPUT이다")
    void keepsBodyValidationError() throws Exception {
        mockMvc.perform(post("/tags/1").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({ApiCommonIdentifierConfig.class, TestController.class})
    @ComponentScan(basePackages = "com.tastyhouse.apicommon.exception")
    static class TestConfig {
    }

    record TagRequest(@NotBlank String name) {
    }

    @RestController
    static class TestController {

        @GetMapping("/first-request/{id}")
        void firstRequest(@PathVariable Long id) {
        }

        @GetMapping("/tags/{id}")
        void findTag(@PathVariable Long id) {
        }

        @PostMapping("/tags/{id}")
        void updateTag(@PathVariable Long id, @Valid @RequestBody TagRequest request) {
        }

        @GetMapping("/named/{tag-id}")
        void findNamed(@PathVariable("tag-id") Long id) {
        }

        @GetMapping("/codes/{code}")
        void findCode(@PathVariable String code) {
        }

        @GetMapping("/search")
        void search(@RequestParam(required = false) Long amount, @RequestParam(required = false) Long shopId) {
        }
    }
}
