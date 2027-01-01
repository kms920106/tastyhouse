package com.tastyhouse.adminapi.integration.product;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductOptionGroupMaxSelectIntegrationTest extends IntegrationTestSupport {

    private static final String GROUPS_PATH = "/api/products/v1/{id}/option-groups";

    private long productId;
    private String bearer;

    @BeforeEach
    void seedProduct() {
        long shopId = fixtures.insertShop("최대 선택 개수 테스트 가게");
        productId = fixtures.insertProduct(shopId, "최대 선택 개수 메뉴", 10_000);
        fixtures.insertProductShopLink(productId, shopId);
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("D1 최대 선택 개수 0으로 등록하면 400 INVALID_INPUT이고 그 메뉴의 묶음이 0건이다")
    void createWithZeroIsRejected() throws Exception {
        create(0)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));

        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM PRODUCT_OPTION_GROUP WHERE product_id = ?", Long.class, productId)).isZero();
    }

    @Test
    @DisplayName("D2 최대 선택 개수 1로 등록하면 200이고 1이 저장된다(허용 대조 D1)")
    void createWithOneSucceeds() throws Exception {
        create(1).andExpect(status().isOk());

        assertThat(jdbc.queryForObject(
            "SELECT max_select FROM PRODUCT_OPTION_GROUP WHERE product_id = ?", Integer.class, productId)).isEqualTo(1);
    }

    private ResultActions create(int maxSelect) throws Exception {
        return mockMvc.perform(post(GROUPS_PATH, productId)
            .header(HttpHeaders.AUTHORIZATION, bearer)
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"name":"토핑 추가","required":false,"multipleSelect":false,"maxSelect":%d,"sort":1,"visible":true}"""
                .formatted(maxSelect)));
    }
}
