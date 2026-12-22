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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductAvailabilityAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String SOLD_OUT_PATH = "/api/products/v1/availability/sold-out";
    private static final String HIDDEN_PATH = "/api/products/v1/availability/hidden";
    private static final String DELETE_PATH = "/api/products/v1";
    private static final String OPTION_SOLD_OUT_PATH = "/api/products/v1/availability/options/sold-out";
    private static final String OPTION_HIDDEN_PATH = "/api/products/v1/availability/options/hidden";

    private long ownerShopId;
    private long otherCeoId;
    private long otherShopId;
    private long ownerProductId;
    private long otherProductId;
    private long ownerOptionId;
    private long otherOptionId;

    @BeforeEach
    void seedProductsAndOptions() {
        long ownerCeoId = fixtures.insertCeo("availability-authz-ceo-a");
        otherCeoId = fixtures.insertCeo("availability-authz-ceo-b");
        ownerShopId = fixtures.insertShop(ownerCeoId, "판매 상태 인가 테스트 가게 A");
        otherShopId = fixtures.insertShop(otherCeoId, "판매 상태 인가 테스트 가게 B");
        long ownerCategoryId = fixtures.insertProductCategory(ownerShopId, "A 메뉴그룹");
        long otherCategoryId = fixtures.insertProductCategory(otherShopId, "B 메뉴그룹");

        ownerProductId = fixtures.insertProduct(ownerShopId, "A 가게 메뉴", 10000);
        fixtures.insertProductShopLink(ownerProductId, ownerShopId, ownerCategoryId);
        long ownerSecondProductId = fixtures.insertProduct(ownerShopId, "A 가게 두 번째 메뉴", 9000);
        fixtures.insertProductShopLink(ownerSecondProductId, ownerShopId, ownerCategoryId);

        otherProductId = fixtures.insertProduct(otherShopId, "B 가게 메뉴", 8000);
        fixtures.insertProductShopLink(otherProductId, otherShopId, otherCategoryId);
        long otherSecondProductId = fixtures.insertProduct(otherShopId, "B 가게 두 번째 메뉴", 7000);
        fixtures.insertProductShopLink(otherSecondProductId, otherShopId, otherCategoryId);

        long ownerGroupId = fixtures.insertProductOptionGroup(ownerProductId, "A 옵션 묶음");
        fixtures.insertProductOptionGroupLink(ownerProductId, ownerGroupId);
        ownerOptionId = fixtures.insertProductOption(ownerGroupId, "A 옵션", 500);
        fixtures.insertProductOption(ownerGroupId, "A 두 번째 옵션", 300);

        long otherGroupId = fixtures.insertProductOptionGroup(otherProductId, "B 옵션 묶음");
        fixtures.insertProductOptionGroupLink(otherProductId, otherGroupId);
        otherOptionId = fixtures.insertProductOption(otherGroupId, "B 옵션", 500);
        fixtures.insertProductOption(otherGroupId, "B 두 번째 옵션", 300);
    }

    @Test
    @DisplayName("V1 다른 점주가 남의 가게 id로 남의 메뉴를 일괄 품절하면 403 SHOP_ACCESS_DENIED이고 메뉴가 판매 중 그대로다")
    void otherOwnerCannotSoldOutWithForeignShopId() throws Exception {
        send(patch(SOLD_OUT_PATH), productsBody(ownerShopId, ownerProductId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(productFlag("is_sold_out", ownerProductId)).isZero();
    }

    @Test
    @DisplayName("V2 다른 점주가 자기 가게 id에 남의 메뉴를 섞어 일괄 품절하면 200이고 남의 메뉴만 PRODUCT_NOT_FOUND로 실패하며 자기 메뉴는 품절된다")
    void foreignProductInOwnShopSoldOutFailsOnlyThatId() throws Exception {
        send(patch(SOLD_OUT_PATH), productsBody(otherShopId, otherProductId, ownerProductId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.succeededIds.length()").value(1))
            .andExpect(jsonPath("$.data.succeededIds[0]").value(otherProductId))
            .andExpect(jsonPath("$.data.failed.length()").value(1))
            .andExpect(jsonPath("$.data.failed[0].id").value(ownerProductId))
            .andExpect(jsonPath("$.data.failed[0].errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(productFlag("is_sold_out", ownerProductId)).isZero();
        assertThat(productFlag("is_sold_out", otherProductId)).isEqualTo(1);
    }

    @Test
    @DisplayName("V3 메뉴 일괄 숨김은 남의 가게 id면 403, 자기 가게 id에 남의 메뉴를 섞으면 그 메뉴만 PRODUCT_NOT_FOUND이고 자기 메뉴는 숨겨진다")
    void hideRejectsForeignShopAndForeignProduct() throws Exception {
        send(patch(HIDDEN_PATH), productsBody(ownerShopId, ownerProductId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        send(patch(HIDDEN_PATH), productsBody(otherShopId, otherProductId, ownerProductId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.succeededIds[0]").value(otherProductId))
            .andExpect(jsonPath("$.data.failed[0].id").value(ownerProductId))
            .andExpect(jsonPath("$.data.failed[0].errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(productFlag("is_visible", ownerProductId)).isEqualTo(1);
        assertThat(productFlag("is_visible", otherProductId)).isZero();
    }

    @Test
    @DisplayName("V4 메뉴 일괄 삭제는 남의 가게 id면 403, 자기 가게 id에 남의 메뉴를 섞으면 그 메뉴만 PRODUCT_NOT_FOUND이고 자기 메뉴는 삭제된다")
    void deleteRejectsForeignShopAndForeignProduct() throws Exception {
        send(delete(DELETE_PATH), productsBody(ownerShopId, ownerProductId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        send(delete(DELETE_PATH), productsBody(otherShopId, otherProductId, ownerProductId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.succeededIds[0]").value(otherProductId))
            .andExpect(jsonPath("$.data.failed[0].id").value(ownerProductId))
            .andExpect(jsonPath("$.data.failed[0].errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(productFlag("is_deleted", ownerProductId)).isZero();
        assertThat(productFlag("is_deleted", otherProductId)).isEqualTo(1);
    }

    @Test
    @DisplayName("V5 옵션 일괄 품절은 남의 가게 id면 403, 자기 가게 id에 남의 옵션을 섞으면 그 옵션만 PRODUCT_NOT_FOUND이며 이름은 내려주지 않고 자기 옵션은 품절된다")
    void optionSoldOutRejectsForeignShopAndForeignOption() throws Exception {
        send(patch(OPTION_SOLD_OUT_PATH), optionsBody(ownerShopId, ownerOptionId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        send(patch(OPTION_SOLD_OUT_PATH), optionsBody(otherShopId, otherOptionId, ownerOptionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.succeededIds[0]").value(otherOptionId))
            .andExpect(jsonPath("$.data.failed[0].id").value(ownerOptionId))
            .andExpect(jsonPath("$.data.failed[0].name").doesNotExist())
            .andExpect(jsonPath("$.data.failed[0].errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(optionFlag("is_sold_out", ownerOptionId)).isZero();
        assertThat(optionFlag("is_sold_out", otherOptionId)).isEqualTo(1);
    }

    @Test
    @DisplayName("V6 옵션 일괄 숨김은 남의 가게 id면 403, 자기 가게 id에 남의 옵션을 섞으면 그 옵션만 PRODUCT_NOT_FOUND이며 이름은 내려주지 않고 자기 옵션은 숨겨진다")
    void optionHideRejectsForeignShopAndForeignOption() throws Exception {
        send(patch(OPTION_HIDDEN_PATH), optionsBody(ownerShopId, ownerOptionId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        send(patch(OPTION_HIDDEN_PATH), optionsBody(otherShopId, otherOptionId, ownerOptionId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.succeededIds[0]").value(otherOptionId))
            .andExpect(jsonPath("$.data.failed[0].id").value(ownerOptionId))
            .andExpect(jsonPath("$.data.failed[0].name").doesNotExist())
            .andExpect(jsonPath("$.data.failed[0].errorCode").value("PRODUCT_NOT_FOUND"));

        assertThat(optionFlag("is_visible", ownerOptionId)).isEqualTo(1);
        assertThat(optionFlag("is_visible", otherOptionId)).isZero();
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.ceo(otherCeoId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private String productsBody(long shopId, long... productIds) {
        StringBuilder ids = new StringBuilder();
        for (long productId : productIds) {
            if (!ids.isEmpty()) {
                ids.append(',');
            }
            ids.append(productId);
        }
        return "{\"shopId\":" + shopId + ",\"productIds\":[" + ids + "]}";
    }

    private String optionsBody(long shopId, long... optionIds) {
        StringBuilder options = new StringBuilder();
        for (long optionId : optionIds) {
            if (!options.isEmpty()) {
                options.append(',');
            }
            options.append("{\"optionId\":").append(optionId).append(",\"optionType\":\"NORMAL\"}");
        }
        return "{\"shopId\":" + shopId + ",\"options\":[" + options + "]}";
    }

    private int productFlag(String column, long productId) {
        return jdbc.queryForObject("SELECT " + column + " FROM PRODUCT WHERE id = ?", Integer.class, productId);
    }

    private int optionFlag(String column, long optionId) {
        return jdbc.queryForObject("SELECT " + column + " FROM PRODUCT_OPTION WHERE id = ?", Integer.class, optionId);
    }
}
