package com.tastyhouse.ceoapi.integration.product;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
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

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.ceoapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class ProductExposureUpdateRaceIntegrationTest extends IntegrationTestSupport {

    private static final String EXPOSURE_PATH = "/api/products/v1/{id}/exposure";
    private static final String START_DATE = "2027-05-01";
    private static final String END_DATE = "2027-05-31";
    private static final int SEEDED_DISCOUNT_PRICE = 9_000;
    private static final int CHANGED_DISCOUNT_PRICE = 12_000;
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long productId;
    private String bearer;

    @BeforeEach
    void seedProduct() {
        long ceoId = fixtures.insertCeo("exposure-race-ceo");
        shopId = fixtures.insertShop(ceoId, "노출 기간 경합 테스트 가게");
        productId = fixtures.insertProduct(shopId, "노출 기간 경합 메뉴", 15_000);
        jdbc.update("UPDATE PRODUCT SET discount_price = ? WHERE id = ?", SEEDED_DISCOUNT_PRICE, productId);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("E1 할인가 변경 대역이 미커밋인 사이 노출 기간 저장이 메뉴 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 새 할인가와 새 노출 기간이 모두 남는다")
    void exposureUpdateKeepsChangedDiscountPrice() throws Exception {
        MockHttpServletResponse response = requestWhileOwnerHoldsRow(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(discountPrice()).isEqualTo(CHANGED_DISCOUNT_PRICE);
        assertExposurePeriodSaved();
    }

    @Test
    @DisplayName("E2 대조: 할인가 변경 대역이 롤백하면 잠금 대기 뒤 200이고, 원래 할인가와 새 노출 기간이 남는다")
    void exposureUpdateAfterRollbackKeepsSeededDiscountPrice() throws Exception {
        MockHttpServletResponse response = requestWhileOwnerHoldsRow(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(discountPrice()).isEqualTo(SEEDED_DISCOUNT_PRICE);
        assertExposurePeriodSaved();
    }

    private MockHttpServletResponse requestWhileOwnerHoldsRow(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection owner = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            owner.setAutoCommit(false);
            changeDiscountPrice(owner);

            pending = executor.submit(this::replaceExposure);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                owner.commit();
            } else {
                owner.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(owner);
            }
            owner.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse replaceExposure() throws Exception {
        String body = """
            {"shopId":%d,"startDate":"%s","endDate":"%s","hours":[]}
            """.formatted(shopId, START_DATE, END_DATE);
        return mockMvc.perform(put(EXPOSURE_PATH, productId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void changeDiscountPrice(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM PRODUCT WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement("UPDATE PRODUCT SET discount_price = ? WHERE id = ?")) {
            lock.setLong(1, productId);
            lock.executeQuery().close();
            update.setInt(1, CHANGED_DISCOUNT_PRICE);
            update.setLong(2, productId);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitQuietly(Future<?> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private void assertExposurePeriodSaved() {
        assertThat(exposureDate("exposure_start_date")).isEqualTo(START_DATE);
        assertThat(exposureDate("exposure_end_date")).isEqualTo(END_DATE);
    }

    private String exposureDate(String column) {
        return jdbc.queryForObject("SELECT CAST(" + column + " AS CHAR) FROM PRODUCT WHERE id = ?", String.class, productId);
    }

    private int discountPrice() {
        return jdbc.queryForObject("SELECT discount_price FROM PRODUCT WHERE id = ?", Integer.class, productId);
    }
}
