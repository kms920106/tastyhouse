package com.tastyhouse.ceoapi.integration.product;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductOptionGroupMaxSelectIntegrationTest extends IntegrationTestSupport {

    private static final String GROUPS_PATH = "/api/products/v1/option-groups";
    private static final String GROUP_PATH = "/api/products/v1/option-groups/{id}";
    private static final String SEEDED_NAME = "토핑 추가";
    private static final String REQUESTED_NAME = "새 옵션 묶음";
    private static final int SEEDED_MAX_SELECT = 3;

    private long ceoId;
    private long shopId;
    private long productId;
    private long groupId;

    @BeforeEach
    void seedOptionGroup() {
        ceoId = fixtures.insertCeo("option-group-max-select-ceo");
        shopId = fixtures.insertShop(ceoId, "최대 선택 개수 테스트 가게");
        productId = fixtures.insertProduct(shopId, "최대 선택 개수 메뉴", 10_000);
        groupId = fixtures.insertProductOptionGroup(productId, SEEDED_NAME);
        fixtures.insertProductOptionGroupLink(productId, groupId);
        fixtures.insertProductOption(groupId, "치즈", 500);
        jdbc.update("UPDATE PRODUCT_OPTION_GROUP SET max_select = ? WHERE id = ?", SEEDED_MAX_SELECT, groupId);
    }

    @Test
    @DisplayName("O1 최대 선택 개수 0으로 등록하면 400 INVALID_INPUT이고 그 메뉴의 묶음 수가 그대로다")
    void createWithZeroIsRejected() throws Exception {
        send(post(GROUPS_PATH), createBody(0))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));

        assertThat(groupCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("O2 최대 선택 개수를 0으로 수정하면 400 INVALID_INPUT이고 이름과 최대 선택 개수가 그대로다")
    void updateToZeroIsRejected() throws Exception {
        send(put(GROUP_PATH, groupId), updateBody(0))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("INVALID_INPUT"));

        assertThat(groupName(groupId)).isEqualTo(SEEDED_NAME);
        assertThat(maxSelect(groupId)).isEqualTo(SEEDED_MAX_SELECT);
    }

    @Test
    @DisplayName("O3 최대 선택 개수 1과 비움으로 등록하면 둘 다 200이고 보낸 값이 저장된다(허용 대조 O1)")
    void createWithOneOrNullSucceeds() throws Exception {
        send(post(GROUPS_PATH), createBody(1)).andExpect(status().isOk());
        assertThat(maxSelect(latestGroupId())).isEqualTo(1);

        send(post(GROUPS_PATH), createBody(null)).andExpect(status().isOk());
        assertThat(maxSelect(latestGroupId())).isNull();

        assertThat(groupCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("O4 최대 선택 개수를 1로 수정하면 200이고 이름과 최대 선택 개수가 바뀐다(허용 대조 O2)")
    void updateToOneSucceeds() throws Exception {
        send(put(GROUP_PATH, groupId), updateBody(1)).andExpect(status().isOk());

        assertThat(groupName(groupId)).isEqualTo(REQUESTED_NAME);
        assertThat(maxSelect(groupId)).isEqualTo(1);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(ceoId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private String createBody(Integer maxSelect) {
        return """
            {"shopId":%d,"productId":%d,"name":"%s","required":false,"multipleSelect":false,"maxSelect":%s}"""
            .formatted(shopId, productId, REQUESTED_NAME, maxSelect);
    }

    private String updateBody(Integer maxSelect) {
        return """
            {"shopId":%d,"name":"%s","required":false,"multipleSelect":false,"maxSelect":%s}"""
            .formatted(shopId, REQUESTED_NAME, maxSelect);
    }

    private long groupCount() {
        return jdbc.queryForObject(
            "SELECT COUNT(*) FROM PRODUCT_OPTION_GROUP WHERE product_id = ?", Long.class, productId);
    }

    private long latestGroupId() {
        return jdbc.queryForObject(
            "SELECT MAX(option_group_id) FROM PRODUCT_OPTION_GROUP_LINK WHERE product_id = ?", Long.class, productId);
    }

    private String groupName(long optionGroupId) {
        return jdbc.queryForObject("SELECT name FROM PRODUCT_OPTION_GROUP WHERE id = ?", String.class, optionGroupId);
    }

    private Integer maxSelect(long optionGroupId) {
        return jdbc.queryForObject(
            "SELECT max_select FROM PRODUCT_OPTION_GROUP WHERE id = ?", Integer.class, optionGroupId);
    }
}
