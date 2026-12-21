package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.TestImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopStorePriceVerificationAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String VERIFICATIONS_PATH = "/api/shops/v1/{id}/store-price-verifications";
    private static final String STORED_FILE_PATH = "integration/2026/12/21/price-list.png";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long productId;
    private long productPriceId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("store-price-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("store-price-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "매장가 인증 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "매장가 인증 인가 통합 테스트 가게 2");
        productId = fixtures.insertProduct(shopId, "국밥", 15000);
        productPriceId = fixtures.insertProductPrice(productId, 15000);
    }

    @Test
    @DisplayName("U1 다른 점주가 남의 가게 매장가 인증을 요청하면 403 SHOP_ACCESS_DENIED이고 요청·항목·색인이 0행이며 저장소 호출이 없다")
    void otherOwnerCannotRequestVerification() throws Exception {
        requestVerification(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_STORE_PRICE_VERIFICATION")).isZero();
        assertThat(itemCount()).isZero();
        assertThat(shopRowCount("SHOP_REQUEST_INDEX")).isZero();
        assertThat(uploadedFileCount()).isZero();
        verify(fileStoragePort, never()).store(any(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("U2 가게 점주가 매장가 인증을 요청하면 200이고 PENDING 요청 1행·항목 1행·STORE_PRICE_VERIFICATION 색인 1행이 생긴다")
    void ownerRequestsVerification() throws Exception {
        given(fileStoragePort.store(any(), anyString(), anyString(), anyString())).willReturn(STORED_FILE_PATH);

        MvcResult result = requestVerification(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk())
            .andReturn();

        long verificationId = ((Number) JsonPath.read(result.getResponse().getContentAsString(), "$.data")).longValue();
        List<Map<String, Object>> verifications = jdbc.queryForList(
            "SELECT id, status FROM SHOP_STORE_PRICE_VERIFICATION WHERE shop_id = ?", shopId);
        assertThat(verifications).hasSize(1);
        assertThat(((Number) verifications.get(0).get("id")).longValue()).isEqualTo(verificationId);
        assertThat(verifications.get(0).get("status")).isEqualTo("PENDING");
        List<Map<String, Object>> items = jdbc.queryForList(
            "SELECT product_price_id, store_price FROM SHOP_STORE_PRICE_VERIFICATION_ITEM WHERE verification_id = ?",
            verificationId);
        assertThat(items).hasSize(1);
        assertThat(((Number) items.get(0).get("product_price_id")).longValue()).isEqualTo(productPriceId);
        assertThat(((Number) items.get(0).get("store_price")).intValue()).isEqualTo(14000);
        List<Map<String, Object>> indexes = jdbc.queryForList(
            "SELECT request_type, source_request_id FROM SHOP_REQUEST_INDEX WHERE shop_id = ?", shopId);
        assertThat(indexes).hasSize(1);
        assertThat(indexes.get(0).get("request_type")).isEqualTo("STORE_PRICE_VERIFICATION");
        assertThat(((Number) indexes.get(0).get("source_request_id")).longValue()).isEqualTo(verificationId);
    }

    private ResultActions requestVerification(String token) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
            "file", "price-list.png", MediaType.IMAGE_PNG_VALUE, TestImages.png(750, 350));
        String items = "[{\"productId\":" + productId + ",\"priceId\":" + productPriceId
            + ",\"storePrice\":14000,\"applyPickupSamePrice\":true}]";
        return mockMvc.perform(multipart(VERIFICATIONS_PATH, shopId)
            .file(file)
            .param("items", items)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private int shopRowCount(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
    }

    private int itemCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM SHOP_STORE_PRICE_VERIFICATION_ITEM", Integer.class);
        return count == null ? 0 : count;
    }

    private int uploadedFileCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM UPLOADED_FILE", Integer.class);
        return count == null ? 0 : count;
    }
}
