package com.tastyhouse.ceoapi.integration.product;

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

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ProductOwnerUpdatePriceIntegrationTest extends IntegrationTestSupport {

    private static final String PRODUCTS_PATH = "/api/products/v1";
    private static final String PRODUCT_PATH = "/api/products/v1/{id}";
    private static final String PRICES_PATH = "/api/products/v1/{id}/prices";
    private static final int STALE_PRICE = 10_000;
    private static final int CURRENT_PRICE = 9_000;
    private static final int PICKUP_PRICE = 7_000;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private String bearer;

    @BeforeEach
    void seedShop() {
        long ceoId = fixtures.insertCeo("base-price-ceo");
        shopId = fixtures.insertShop(ceoId, "정가 동기화 테스트 가게");
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("U1 가격을 9,000원으로 바꾼 뒤 옛 화면의 정가 10,000원을 실어 메뉴를 수정하면 이름만 바뀌고 정가와 가격 행은 9,000원이다")
    void staleOriginalPriceIsIgnored() throws Exception {
        long productId = fixtures.insertProduct(shopId, "정가 동기화 메뉴", STALE_PRICE);
        fixtures.insertProductPrice(productId, STALE_PRICE);

        send(put(PRICES_PATH, productId), """
            {"shopId":%d,"prices":[{"priceName":"기본","deliveryPrice":%d,"sort":0}]}
            """.formatted(shopId, CURRENT_PRICE));
        send(put(PRODUCT_PATH, productId), productBody("정가 동기화 메뉴 개명"));

        assertThat(jdbc.queryForObject("SELECT name FROM PRODUCT WHERE id = ?", String.class, productId))
            .isEqualTo("정가 동기화 메뉴 개명");
        assertThat(originalPrice(productId)).isEqualTo(CURRENT_PRICE);
        assertThat(deliveryPrice(productId)).isEqualTo(CURRENT_PRICE);
    }

    @Test
    @DisplayName("U2 점주가 메뉴를 만들면 배달가가 정가와 같은 가격 행 1개가 함께 만들어진다")
    void createRegistersBasePriceRow() throws Exception {
        send(post(PRODUCTS_PATH), productBody("새 메뉴"));

        long productId = jdbc.queryForObject("SELECT id FROM PRODUCT WHERE shop_id = ?", Long.class, shopId);
        assertThat(originalPrice(productId)).isEqualTo(STALE_PRICE);
        assertThat(deliveryPrice(productId)).isEqualTo(STALE_PRICE);
    }

    @Test
    @DisplayName("U3 메뉴 생성이 만든 가격명 없는 단일 가격 행을 가격명 없이 9,000원으로 교체하면 2xx이고 같은 행과 정가가 9,000원이 된다")
    void singlePriceRowWithoutNameCanBeReplaced() throws Exception {
        send(post(PRODUCTS_PATH), productBody("가격명 없는 메뉴"));
        long productId = jdbc.queryForObject("SELECT id FROM PRODUCT WHERE shop_id = ?", Long.class, shopId);
        long priceId = jdbc.queryForObject("SELECT id FROM PRODUCT_PRICE WHERE product_id = ?", Long.class, productId);

        send(put(PRICES_PATH, productId), """
            {"shopId":%d,"prices":[{"id":%d,"priceName":null,"deliveryPrice":%d,"sort":0}]}
            """.formatted(shopId, priceId, CURRENT_PRICE));

        assertThat(jdbc.queryForObject("SELECT id FROM PRODUCT_PRICE WHERE product_id = ?", Long.class, productId))
            .isEqualTo(priceId);
        assertThat(deliveryPrice(productId)).isEqualTo(CURRENT_PRICE);
        assertThat(originalPrice(productId)).isEqualTo(CURRENT_PRICE);
    }

    @Test
    @DisplayName("U4 픽업가 7,000원인 메뉴에 할인가 8,000원을 저장하면 400 PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE이고 이름과 할인가가 그대로다")
    void discountAbovePickupPriceIsRejected() throws Exception {
        long productId = insertProductWithPickupPrice();

        mockMvc.perform(put(PRODUCT_PATH, productId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(discountBody("개명 시도", PICKUP_PRICE + 1_000)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errorCode").value("PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE"));

        assertThat(productName(productId)).isEqualTo("픽업가 메뉴");
        assertThat(discountPrice(productId)).isNull();
    }

    @Test
    @DisplayName("U5 U4의 허용 대조: 할인가가 픽업가와 같은 7,000원이면 2xx이고 이름과 할인가가 저장된다")
    void discountEqualToPickupPriceIsSaved() throws Exception {
        long productId = insertProductWithPickupPrice();

        send(put(PRODUCT_PATH, productId), discountBody("픽업가 메뉴 개명", PICKUP_PRICE));

        assertThat(productName(productId)).isEqualTo("픽업가 메뉴 개명");
        assertThat(discountPrice(productId)).isEqualTo(PICKUP_PRICE);
    }

    @Test
    @DisplayName("U6 픽업가를 7,000원으로 바꾸는 승인 대역이 미커밋인 사이 할인가 8,000원 저장이 상품 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 400이고 할인가가 비어 있다")
    void discountAboveJustApprovedPickupPriceIsRejected() throws Exception {
        long productId = fixtures.insertProduct(shopId, "승인 경합 메뉴", STALE_PRICE);
        fixtures.insertProductPrice(productId, STALE_PRICE);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection approval = openAppUserConnection()) {
            approval.setAutoCommit(false);
            try (PreparedStatement lock = approval.prepareStatement("SELECT id FROM PRODUCT WHERE id = ? FOR UPDATE");
                 PreparedStatement price = approval.prepareStatement(
                     "UPDATE PRODUCT_PRICE SET pickup_price = ? WHERE product_id = ?")) {
                lock.setLong(1, productId);
                lock.executeQuery().close();
                price.setInt(1, PICKUP_PRICE);
                price.setLong(2, productId);
                assertThat(price.executeUpdate()).isEqualTo(1);
            }

            Future<MockHttpServletResponse> pending = executor.submit(() -> mockMvc.perform(put(PRODUCT_PATH, productId)
                    .header(HttpHeaders.AUTHORIZATION, bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(discountBody("승인 경합 메뉴", PICKUP_PRICE + 1_000)))
                .andReturn()
                .getResponse());
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            approval.commit();

            MockHttpServletResponse response = pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getContentAsString())
                .contains("\"errorCode\":\"PRODUCT_DISCOUNT_PRICE_EXCEEDS_SELLING_PRICE\"");
        } finally {
            executor.shutdownNow();
        }

        assertThat(discountPrice(productId)).isNull();
    }

    private long insertProductWithPickupPrice() {
        long productId = fixtures.insertProduct(shopId, "픽업가 메뉴", STALE_PRICE);
        fixtures.insertProductPrice(productId, STALE_PRICE);
        jdbc.update("UPDATE PRODUCT_PRICE SET pickup_price = ? WHERE product_id = ?", PICKUP_PRICE, productId);
        return productId;
    }

    private String discountBody(String name, int discountPrice) {
        return "{\"shopId\":%d,\"name\":\"%s\",\"originalPrice\":%d,\"discountPrice\":%d}"
            .formatted(shopId, name, STALE_PRICE, discountPrice);
    }

    private String productName(long productId) {
        return jdbc.queryForObject("SELECT name FROM PRODUCT WHERE id = ?", String.class, productId);
    }

    private Integer discountPrice(long productId) {
        return jdbc.queryForObject("SELECT discount_price FROM PRODUCT WHERE id = ?", Integer.class, productId);
    }

    private void send(MockHttpServletRequestBuilder request, String body) throws Exception {
        mockMvc.perform(request
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andExpect(status().is2xxSuccessful());
    }

    private String productBody(String name) {
        return "{\"shopId\":%d,\"name\":\"%s\",\"originalPrice\":%d}".formatted(shopId, name, STALE_PRICE);
    }

    private int originalPrice(long productId) {
        return jdbc.queryForObject("SELECT original_price FROM PRODUCT WHERE id = ?", Integer.class, productId);
    }

    private int deliveryPrice(long productId) {
        return jdbc.queryForObject("SELECT delivery_price FROM PRODUCT_PRICE WHERE product_id = ?", Integer.class, productId);
    }
}
