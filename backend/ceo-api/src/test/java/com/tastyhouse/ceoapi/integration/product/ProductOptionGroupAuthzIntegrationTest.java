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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductOptionGroupAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String MERGE_PATH = "/api/products/v1/option-groups/{id}/merge";
    private static final String GROUP_PATH = "/api/products/v1/option-groups/{id}";
    private static final String OWNER_GROUP_NAME = "A 옵션 묶음";
    private static final String HIJACKED_NAME = "탈취";

    private long ownerCeoId;
    private long otherCeoId;
    private long ownerShopId;
    private long otherShopId;
    private long ownerGroupId;
    private long otherGroupId;
    private long otherSecondGroupId;
    private long otherSecondProductId;

    @BeforeEach
    void seedOptionGroups() {
        ownerCeoId = fixtures.insertCeo("option-group-authz-ceo-a");
        otherCeoId = fixtures.insertCeo("option-group-authz-ceo-b");
        ownerShopId = fixtures.insertShop(ownerCeoId, "옵션그룹 인가 테스트 가게 A");
        otherShopId = fixtures.insertShop(otherCeoId, "옵션그룹 인가 테스트 가게 B");

        long ownerProductId = fixtures.insertProduct(ownerShopId, "A 가게 메뉴", 10000);
        ownerGroupId = fixtures.insertProductOptionGroup(ownerProductId, OWNER_GROUP_NAME);
        fixtures.insertProductOptionGroupLink(ownerProductId, ownerGroupId);
        fixtures.insertProductOption(ownerGroupId, "A 옵션", 500);

        long otherProductId = fixtures.insertProduct(otherShopId, "B 가게 메뉴", 8000);
        otherGroupId = fixtures.insertProductOptionGroup(otherProductId, "B 옵션 묶음");
        fixtures.insertProductOptionGroupLink(otherProductId, otherGroupId);
        fixtures.insertProductOption(otherGroupId, "B 옵션", 500);

        otherSecondProductId = fixtures.insertProduct(otherShopId, "B 가게 두 번째 메뉴", 7000);
        otherSecondGroupId = fixtures.insertProductOptionGroup(otherSecondProductId, "B 두 번째 옵션 묶음");
        fixtures.insertProductOptionGroupLink(otherSecondProductId, otherSecondGroupId);
        fixtures.insertProductOption(otherSecondGroupId, "B 두 번째 옵션", 300);
    }

    @Test
    @DisplayName("G1 다른 점주가 자기 기준 그룹에 남의 옵션그룹을 섞어 합치면 400 PRODUCT_OPTION_GROUP_SHOP_MISMATCH이고 그룹과 연결이 그대로다")
    void otherOwnerCannotMergeForeignGroupIntoOwnGroup() throws Exception {
        send(post(MERGE_PATH, otherGroupId), otherCeoId, mergeBody(otherShopId, otherSecondGroupId, ownerGroupId))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_OPTION_GROUP_SHOP_MISMATCH"));

        assertThat(groupVisible(ownerGroupId)).isEqualTo(1);
        assertThat(groupVisible(otherSecondGroupId)).isEqualTo(1);
        assertThat(linkedGroupId(otherSecondProductId)).isEqualTo(otherSecondGroupId);
        assertThat(mergeHistoryCount()).isZero();
    }

    @Test
    @DisplayName("G2 다른 점주가 남의 옵션그룹을 기준으로 자기 가게 id로 합치면 404 PRODUCT_OPTION_GROUP_NOT_FOUND이고 그룹이 그대로다")
    void otherOwnerCannotMergeIntoForeignBaseGroup() throws Exception {
        send(post(MERGE_PATH, ownerGroupId), otherCeoId, mergeBody(otherShopId, otherGroupId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_OPTION_GROUP_NOT_FOUND"));

        assertThat(groupVisible(otherGroupId)).isEqualTo(1);
        assertThat(mergeHistoryCount()).isZero();
    }

    @Test
    @DisplayName("G3 다른 점주가 남의 가게 id를 본문에 실어 옵션그룹을 합치면 403 SHOP_ACCESS_DENIED다")
    void otherOwnerCannotMergeWithForeignShopId() throws Exception {
        send(post(MERGE_PATH, ownerGroupId), otherCeoId, mergeBody(ownerShopId, otherGroupId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(mergeHistoryCount()).isZero();
    }

    @Test
    @DisplayName("G4 다른 점주가 자기 가게 id로 남의 옵션그룹 이름을 바꾸면 404 PRODUCT_OPTION_GROUP_NOT_FOUND이고 이름이 그대로다")
    void otherOwnerCannotUpdateForeignGroup() throws Exception {
        send(put(GROUP_PATH, ownerGroupId), otherCeoId, updateBody(otherShopId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_OPTION_GROUP_NOT_FOUND"));

        assertThat(groupName(ownerGroupId)).isEqualTo(OWNER_GROUP_NAME);
    }

    @Test
    @DisplayName("G5 다른 점주가 자기 가게 id로 남의 옵션그룹을 삭제하면 404 PRODUCT_OPTION_GROUP_NOT_FOUND이고 그룹이 노출 그대로다")
    void otherOwnerCannotDeleteForeignGroup() throws Exception {
        send(delete(GROUP_PATH, ownerGroupId), otherCeoId, shopBody(otherShopId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_OPTION_GROUP_NOT_FOUND"));

        assertThat(groupVisible(ownerGroupId)).isEqualTo(1);
    }

    @Test
    @DisplayName("G6 다른 점주가 남의 가게 id를 본문에 실어 남의 옵션그룹을 수정·삭제하면 둘 다 403 SHOP_ACCESS_DENIED이고 그룹이 그대로다")
    void otherOwnerCannotUpdateOrDeleteWithForeignShopId() throws Exception {
        send(put(GROUP_PATH, ownerGroupId), otherCeoId, updateBody(ownerShopId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        send(delete(GROUP_PATH, ownerGroupId), otherCeoId, shopBody(ownerShopId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(groupName(ownerGroupId)).isEqualTo(OWNER_GROUP_NAME);
        assertThat(groupVisible(ownerGroupId)).isEqualTo(1);
    }

    @Test
    @DisplayName("G7 가게 점주가 자기 옵션그룹 이름을 바꾸고 삭제하면 둘 다 200이고 이름이 바뀐 뒤 감춰진다(허용 대조 G4·G5·G6)")
    void ownerUpdatesAndDeletesOwnGroup() throws Exception {
        send(put(GROUP_PATH, ownerGroupId), ownerCeoId, updateBody(ownerShopId))
            .andExpect(status().isOk());
        assertThat(groupName(ownerGroupId)).isEqualTo(HIJACKED_NAME);

        send(delete(GROUP_PATH, ownerGroupId), ownerCeoId, shopBody(ownerShopId))
            .andExpect(status().isOk());
        assertThat(groupVisible(ownerGroupId)).isZero();
    }

    @Test
    @DisplayName("G8 가게 점주가 자기 옵션그룹끼리 합치면 200이고 흡수 그룹이 감춰지며 그 메뉴가 기준 그룹에 연결된다(허용 대조 G1·G2·G3)")
    void ownerMergesOwnGroups() throws Exception {
        send(post(MERGE_PATH, otherGroupId), otherCeoId, mergeBody(otherShopId, otherSecondGroupId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").value(otherGroupId));

        assertThat(groupVisible(otherSecondGroupId)).isZero();
        assertThat(linkedGroupId(otherSecondProductId)).isEqualTo(otherGroupId);
        assertThat(mergeHistoryCount()).isEqualTo(1);
    }

    private ResultActions send(MockHttpServletRequestBuilder request, long ceoId, String body) throws Exception {
        return mockMvc.perform(request
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(ceoId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private String mergeBody(long shopId, long... optionGroupIds) {
        StringBuilder ids = new StringBuilder();
        for (long optionGroupId : optionGroupIds) {
            if (!ids.isEmpty()) {
                ids.append(',');
            }
            ids.append(optionGroupId);
        }
        return "{\"shopId\":" + shopId + ",\"optionGroupIds\":[" + ids + "],\"entryType\":\"RECOMMENDED\"}";
    }

    private String updateBody(long shopId) {
        return "{\"shopId\":" + shopId + ",\"name\":\"" + HIJACKED_NAME
            + "\",\"required\":false,\"multipleSelect\":false}";
    }

    private String shopBody(long shopId) {
        return "{\"shopId\":" + shopId + "}";
    }

    private int groupVisible(long optionGroupId) {
        return jdbc.queryForObject("SELECT is_visible FROM PRODUCT_OPTION_GROUP WHERE id = ?", Integer.class, optionGroupId);
    }

    private String groupName(long optionGroupId) {
        return jdbc.queryForObject("SELECT name FROM PRODUCT_OPTION_GROUP WHERE id = ?", String.class, optionGroupId);
    }

    private long linkedGroupId(long productId) {
        return jdbc.queryForObject(
            "SELECT option_group_id FROM PRODUCT_OPTION_GROUP_LINK WHERE product_id = ?", Long.class, productId);
    }

    private long mergeHistoryCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM PRODUCT_OPTION_GROUP_MERGE_HISTORY", Long.class);
    }
}
