package com.tastyhouse.infrastructure.bbq;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.tastyhouse.application.crawling.bbq.port.out.BbqProductSubOptionResponse;
import com.tastyhouse.application.crawling.bbq.port.out.SubOptionItemDetailResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BbqMenuAdapterTest {

    private static final String BASE_URL = "https://bbq.test";
    private static final String SUB_OPTIONS_JSON = """
        [{"id":1,"subOptionTitle":"사이드 추가선택","requiredSelectCount":0,"maxSelectCount":3,
          "subOptionItemDetailResponseList":[
            {"id":11,"itemTitle":"치즈볼","addPrice":5000,"isSoldOut":false,"isHidden":false,"tags":[]},
            {"id":12,"itemTitle":"단종 메뉴","addPrice":3000,"isSoldOut":false,"isHidden":true,"tags":[]},
            {"id":13,"itemTitle":"숨김 키 없음","addPrice":1000,"isSoldOut":false,"tags":[]},
            {"id":14,"itemTitle":"가격 누락","addPrice":null,"isSoldOut":true,"isHidden":false,"tags":[]}]}]
        """;

    private MockRestServiceServer server;
    private BbqMenuAdapter adapter;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new BbqMenuAdapter(new BbqApiClient(builder, new BbqProperties(BASE_URL)));
    }

    @Test
    @DisplayName("외부 JSON의 isHidden을 숨김 값으로 읽고, 키가 없으면 숨김 아님으로, 추가 금액 null은 null로 넘긴다")
    void fetchMenuSubOptions_readsExternalKeys() {
        server.expect(requestTo(BASE_URL + "/api/delivery/menu/sub-option/30352"))
            .andRespond(withSuccess(SUB_OPTIONS_JSON, MediaType.APPLICATION_JSON));

        List<BbqProductSubOptionResponse> subOptions = adapter.fetchMenuSubOptions(30352L);

        assertThat(subOptions).singleElement().satisfies(subOption ->
            assertThat(subOption.subOptionItemDetailResponseList()).containsExactly(
                SubOptionItemDetailResponse.from(11L, "치즈볼", 5_000, false, false),
                SubOptionItemDetailResponse.from(12L, "단종 메뉴", 3_000, false, true),
                SubOptionItemDetailResponse.from(13L, "숨김 키 없음", 1_000, false, false),
                SubOptionItemDetailResponse.from(14L, "가격 누락", null, true, false)
            ));
        server.verify();
    }
}
