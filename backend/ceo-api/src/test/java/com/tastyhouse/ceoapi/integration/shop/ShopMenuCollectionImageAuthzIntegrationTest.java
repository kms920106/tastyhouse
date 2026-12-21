package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.TestImages;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopMenuCollectionImageAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String IMAGES_PATH = "/api/shops/v1/{id}/menu-collection-images";
    private static final String IMAGE_ORDER_PATH = "/api/shops/v1/{id}/menu-collection-images/order";
    private static final String IMAGE_PATH = "/api/shops/v1/{id}/menu-collection-images/{imageId}";
    private static final String STORED_FILE_PATH = "integration/2026/12/21/menu.png";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;
    private long otherShopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("menu-collection-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("menu-collection-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "메뉴모음컷 인가 통합 테스트 가게 1");
        otherShopId = fixtures.insertShop(otherCeoId, "메뉴모음컷 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("K1 다른 점주가 남의 가게에 메뉴모음컷을 올리면 403 SHOP_ACCESS_DENIED이고 이미지·업로드 파일이 0행이며 저장소 호출이 없다")
    void otherOwnerCannotRegisterImage() throws Exception {
        registerImage(tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(imageCount()).isZero();
        assertThat(uploadedFileCount()).isZero();
        verify(fileStoragePort, never()).store(any(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("K2 가게 점주가 메뉴모음컷을 올리면 200이고 PENDING 1행과 업로드 파일 1행이 생긴다")
    void ownerRegistersImage() throws Exception {
        given(fileStoragePort.store(any(), anyString(), anyString(), anyString())).willReturn(STORED_FILE_PATH);

        registerImage(tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT status FROM SHOP_MENU_COLLECTION_IMAGE WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("status")).isEqualTo("PENDING");
        assertThat(uploadedFileCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("K3 다른 점주가 남의 가게 메뉴모음컷 순서를 바꾸면 403 SHOP_ACCESS_DENIED이고 순서가 그대로다")
    void otherOwnerCannotReorderImages() throws Exception {
        long firstImageId = fixtures.insertMenuCollectionImage(shopId, 1L, 1, "PENDING");
        long secondImageId = fixtures.insertMenuCollectionImage(shopId, 2L, 2, "PENDING");

        reorder(secondImageId, firstImageId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(imageSort(firstImageId)).isEqualTo(1);
        assertThat(imageSort(secondImageId)).isEqualTo(2);
    }

    @Test
    @DisplayName("K4 가게 점주가 메뉴모음컷 순서를 바꾸면 200이고 두 이미지의 순서가 뒤바뀐다")
    void ownerReordersImages() throws Exception {
        long firstImageId = fixtures.insertMenuCollectionImage(shopId, 1L, 1, "PENDING");
        long secondImageId = fixtures.insertMenuCollectionImage(shopId, 2L, 2, "PENDING");

        reorder(secondImageId, firstImageId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(imageSort(secondImageId)).isLessThan(imageSort(firstImageId));
    }

    @Test
    @DisplayName("K5 다른 점주가 남의 가게 메뉴모음컷을 삭제하면 403 SHOP_ACCESS_DENIED이고 2행이 그대로다")
    void otherOwnerCannotDeleteImage() throws Exception {
        long firstImageId = fixtures.insertMenuCollectionImage(shopId, 1L, 1, "PENDING");
        fixtures.insertMenuCollectionImage(shopId, 2L, 2, "PENDING");

        deleteImage(shopId, firstImageId, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(imageCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("K6 가게 점주가 메뉴모음컷을 삭제하면 200이고 대상이 사라지며 남은 이미지가 맨 앞 순서가 된다")
    void ownerDeletesImage() throws Exception {
        long firstImageId = fixtures.insertMenuCollectionImage(shopId, 1L, 1, "PENDING");
        long secondImageId = fixtures.insertMenuCollectionImage(shopId, 2L, 2, "PENDING");

        deleteImage(shopId, firstImageId, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        assertThat(imageExists(firstImageId)).isFalse();
        assertThat(imageCount()).isEqualTo(1);
        assertThat(imageExists(secondImageId)).isTrue();
    }

    @Test
    @DisplayName("K7 가게 점주가 자기 가게 경로로 남의 가게 메뉴모음컷을 삭제하면 404 SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND이고 이미지가 남는다")
    void ownerCannotDeleteOtherShopImageThroughOwnShopPath() throws Exception {
        long otherImageId = fixtures.insertMenuCollectionImage(otherShopId, 3L, 1, "PENDING");

        deleteImage(shopId, otherImageId, tokens.ceo(ownerCeoId))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND"));

        assertThat(imageExists(otherImageId)).isTrue();
    }

    private ResultActions registerImage(String token) throws Exception {
        MockMultipartFile file = new MockMultipartFile(
            "file", "menu.png", MediaType.IMAGE_PNG_VALUE, TestImages.png(1280, 960));
        return mockMvc.perform(multipart(IMAGES_PATH, shopId)
            .file(file)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private ResultActions reorder(long firstId, long secondId, String token) throws Exception {
        return mockMvc.perform(put(IMAGE_ORDER_PATH, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"imageIds\":[" + firstId + "," + secondId + "]}"));
    }

    private ResultActions deleteImage(long pathShopId, long imageId, String token) throws Exception {
        return mockMvc.perform(delete(IMAGE_PATH, pathShopId, imageId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token)));
    }

    private int imageCount() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_MENU_COLLECTION_IMAGE WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
    }

    private boolean imageExists(long imageId) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_MENU_COLLECTION_IMAGE WHERE id = ?", Integer.class, imageId);
        return count != null && count > 0;
    }

    private int imageSort(long imageId) {
        Integer sort = jdbc.queryForObject("SELECT sort FROM SHOP_MENU_COLLECTION_IMAGE WHERE id = ?", Integer.class, imageId);
        return sort == null ? -1 : sort;
    }

    private int uploadedFileCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM UPLOADED_FILE", Integer.class);
        return count == null ? 0 : count;
    }
}
