package com.tastyhouse.adminapi.integration.product;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.adminapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class ProductBasePriceSyncIntegrationTest extends IntegrationTestSupport {

    private static final String PRODUCTS_PATH = "/api/products/v1";
    private static final String PRODUCT_PATH = "/api/products/v1/{id}";
    private static final int SEEDED_PRICE = 10_000;
    private static final int SEEDED_DISCOUNT_PRICE = 9_000;
    private static final int STORE_PRICE = 11_000;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private String bearer;

    @BeforeEach
    void seedShop() {
        shopId = fixtures.insertShop("정가 동기화 테스트 가게");
        bearer = tokens.bearer(tokens.superAdmin(fixtures.seedAccountId()));
    }

    @Test
    @DisplayName("B1 메뉴를 만들면 배달가가 정가와 같고 sort가 0인 가격 행 1개가 함께 만들어진다")
    void createRegistersBasePriceRow() throws Exception {
        assertThat(send(post(PRODUCTS_PATH), body(SEEDED_PRICE, null)).getStatus()).isBetween(200, 299);

        long productId = jdbc.queryForObject("SELECT id FROM PRODUCT WHERE shop_id = ?", Long.class, shopId);
        assertThat(originalPrice(productId)).isEqualTo(SEEDED_PRICE);
        assertThat(jdbc.queryForMap("SELECT delivery_price, sort FROM PRODUCT_PRICE WHERE product_id = ?", productId))
            .containsEntry("delivery_price", SEEDED_PRICE)
            .containsEntry("sort", 0);
    }

    @Test
    @DisplayName("B2 정가를 바꾸면 기본 가격 행 배달가와 정가가 함께 바뀌고 다른 가격 행은 그대로다")
    void updateChangesBasePriceRow() throws Exception {
        long productId = insertProductWithPrice();
        long otherPriceId = fixtures.insertProductPrice(productId, 13_000);
        jdbc.update("UPDATE PRODUCT_PRICE SET sort = 1, price_name = '곱빼기' WHERE id = ?", otherPriceId);

        assertThat(send(put(PRODUCT_PATH, productId), body(12_000, null)).getStatus()).isEqualTo(200);

        assertThat(originalPrice(productId)).isEqualTo(12_000);
        assertThat(baseDeliveryPrice(productId)).isEqualTo(12_000);
        assertThat(jdbc.queryForObject("SELECT delivery_price FROM PRODUCT_PRICE WHERE id = ?", Integer.class, otherPriceId))
            .isEqualTo(13_000);
    }

    @Test
    @DisplayName("B3 정가와 할인가를 함께 내리면 새 정가가 옛 할인가보다 낮아도 200이고 셋이 모두 반영된다")
    void simultaneousDecreaseSucceeds() throws Exception {
        long productId = insertProductWithPrice();
        jdbc.update("UPDATE PRODUCT SET discount_price = ? WHERE id = ?", SEEDED_DISCOUNT_PRICE, productId);

        assertThat(send(put(PRODUCT_PATH, productId), body(8_000, 7_000)).getStatus()).isEqualTo(200);

        assertThat(originalPrice(productId)).isEqualTo(8_000);
        assertThat(baseDeliveryPrice(productId)).isEqualTo(8_000);
        assertThat(jdbc.queryForObject("SELECT discount_price FROM PRODUCT WHERE id = ?", Integer.class, productId))
            .isEqualTo(7_000);
    }

    @Test
    @DisplayName("B4 할인가가 정가보다 크면 400 PRODUCT_DISCOUNT_PRICE_EXCEEDS_ORIGINAL이고 정가와 가격 행이 그대로다")
    void discountAboveOriginalIsRejected() throws Exception {
        long productId = insertProductWithPrice();

        MockHttpServletResponse response = send(put(PRODUCT_PATH, productId), body(8_000, 9_000));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"PRODUCT_DISCOUNT_PRICE_EXCEEDS_ORIGINAL\"");
        assertThat(originalPrice(productId)).isEqualTo(SEEDED_PRICE);
        assertThat(baseDeliveryPrice(productId)).isEqualTo(SEEDED_PRICE);
    }

    @Test
    @DisplayName("B5 매장가 승인 대역이 미커밋인 사이 정가를 매장가보다 올리면 가게 잠금을 기다렸다가(LOCK WAIT 관측) 200이고, 방금 승인된 매장가와 가게 인증이 함께 해제된다")
    void updateAfterApprovalClearsVerification() throws Exception {
        long productId = insertProductWithPrice();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection approval = openAppUserConnection()) {
            approval.setAutoCommit(false);
            try (PreparedStatement shop = approval.prepareStatement(
                     "UPDATE SHOP SET is_store_price_verified = 1 WHERE id = ?")) {
                shop.setLong(1, shopId);
                assertThat(shop.executeUpdate()).isEqualTo(1);
            }

            Future<MockHttpServletResponse> pending =
                executor.submit(() -> send(put(PRODUCT_PATH, productId), body(12_000, null)));
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            try (PreparedStatement price = approval.prepareStatement(
                     "UPDATE PRODUCT_PRICE SET store_price = ? WHERE product_id = ?")) {
                price.setInt(1, STORE_PRICE);
                price.setLong(2, productId);
                assertThat(price.executeUpdate()).isEqualTo(1);
            }
            approval.commit();

            assertThat(pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS).getStatus()).isEqualTo(200);
        } finally {
            executor.shutdownNow();
        }

        assertThat(baseDeliveryPrice(productId)).isEqualTo(12_000);
        assertThat(jdbc.queryForObject("SELECT store_price FROM PRODUCT_PRICE WHERE product_id = ?", Integer.class, productId))
            .isNull();
        assertThat(jdbc.queryForObject("SELECT is_store_price_verified FROM SHOP WHERE id = ?", Integer.class, shopId))
            .isZero();
    }

    @Test
    @DisplayName("B6 메뉴그룹 없이 메뉴를 만들면 200대이고 메뉴와 가게 연결의 메뉴그룹이 비어 있으며 가격 행이 정가와 같다")
    void createWithoutCategorySucceeds() throws Exception {
        assertThat(send(post(PRODUCTS_PATH), bodyWithoutCategory(SEEDED_PRICE)).getStatus()).isBetween(200, 299);

        long productId = jdbc.queryForObject("SELECT id FROM PRODUCT WHERE shop_id = ?", Long.class, shopId);
        assertThat(productCategoryId(productId)).isNull();
        assertThat(jdbc.queryForObject(
            "SELECT product_category_id FROM PRODUCT_SHOP_LINK WHERE product_id = ?", Long.class, productId)).isNull();
        assertThat(originalPrice(productId)).isEqualTo(SEEDED_PRICE);
        assertThat(baseDeliveryPrice(productId)).isEqualTo(SEEDED_PRICE);
    }

    @Test
    @DisplayName("B7 메뉴그룹 없는 메뉴의 정가를 메뉴그룹 없이 수정하면 200이고 메뉴그룹은 빈 채로 정가와 기본 가격 행이 함께 바뀐다")
    void updateWithoutCategorySucceeds() throws Exception {
        long productId = insertProductWithPrice();
        assertThat(productCategoryId(productId)).isNull();

        assertThat(send(put(PRODUCT_PATH, productId), bodyWithoutCategory(12_000)).getStatus()).isEqualTo(200);

        assertThat(productCategoryId(productId)).isNull();
        assertThat(originalPrice(productId)).isEqualTo(12_000);
        assertThat(baseDeliveryPrice(productId)).isEqualTo(12_000);
    }

    @Test
    @DisplayName("B8 둘째 가격 행이 7,000원인 메뉴를 정가 12,000원·할인가 8,000원으로 수정하면 400 PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE이고 정가·할인가·모든 가격 행이 그대로다")
    void discountAboveOtherPriceRowIsRejected() throws Exception {
        long productId = insertProductWithPrice();
        long otherPriceId = fixtures.insertProductPrice(productId, 7_000);
        jdbc.update("UPDATE PRODUCT_PRICE SET sort = 1, price_name = '소' WHERE id = ?", otherPriceId);

        MockHttpServletResponse response = send(put(PRODUCT_PATH, productId), body(12_000, 8_000));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getContentAsString()).contains("\"errorCode\":\"PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE\"");
        assertThat(originalPrice(productId)).isEqualTo(SEEDED_PRICE);
        assertThat(jdbc.queryForObject("SELECT discount_price FROM PRODUCT WHERE id = ?", Integer.class, productId)).isNull();
        assertThat(jdbc.queryForList(
            "SELECT delivery_price FROM PRODUCT_PRICE WHERE product_id = ? ORDER BY sort", Integer.class, productId))
            .containsExactly(SEEDED_PRICE, 7_000);
    }

    private long insertProductWithPrice() {
        long productId = fixtures.insertProduct(shopId, "정가 동기화 메뉴", SEEDED_PRICE);
        fixtures.insertProductShopLink(productId, shopId);
        fixtures.insertProductPrice(productId, SEEDED_PRICE);
        return productId;
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mockMvc.perform(request
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private String body(int originalPrice, Integer discountPrice) {
        return """
            {"shopId":%d,"productCategoryId":1,"name":"정가 동기화 메뉴","originalPrice":%d,"discountPrice":%s,\
            "representative":false,"soldOut":false,"visible":true,"sort":1}""".formatted(shopId, originalPrice, discountPrice);
    }

    private String bodyWithoutCategory(int originalPrice) {
        return body(originalPrice, null).replace("\"productCategoryId\":1,", "");
    }

    private Long productCategoryId(long productId) {
        return jdbc.queryForObject("SELECT product_category_id FROM PRODUCT WHERE id = ?", Long.class, productId);
    }

    private int originalPrice(long productId) {
        return jdbc.queryForObject("SELECT original_price FROM PRODUCT WHERE id = ?", Integer.class, productId);
    }

    private int baseDeliveryPrice(long productId) {
        return jdbc.queryForObject(
            "SELECT delivery_price FROM PRODUCT_PRICE WHERE product_id = ? ORDER BY sort, id LIMIT 1", Integer.class, productId);
    }
}
