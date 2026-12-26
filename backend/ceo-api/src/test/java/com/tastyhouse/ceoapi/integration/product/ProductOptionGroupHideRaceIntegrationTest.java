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

class ProductOptionGroupHideRaceIntegrationTest extends IntegrationTestSupport {

    private static final String GROUP_PATH = "/api/products/v1/option-groups/{id}";
    private static final String ORIGINAL_NAME = "숨김 경합 원래 옵션그룹";
    private static final String UPDATED_NAME = "숨김 경합 수정 옵션그룹";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long shopId;
    private long optionGroupId;
    private String bearer;

    @BeforeEach
    void seedOptionGroup() {
        long ceoId = fixtures.insertCeo("option-group-hide-race-ceo");
        shopId = fixtures.insertShop(ceoId, "옵션그룹 숨김 경합 테스트 가게");
        long productId = fixtures.insertProduct(shopId, "옵션그룹 숨김 경합 메뉴", 10_000);
        optionGroupId = fixtures.insertProductOptionGroup(productId, ORIGINAL_NAME);
        fixtures.insertProductOptionGroupLink(productId, optionGroupId);
        fixtures.insertProductOption(optionGroupId, "숨김 경합 옵션", 500);
        bearer = tokens.bearer(tokens.ceo(ceoId));
    }

    @Test
    @DisplayName("G1 삭제 대역(옵션그룹 FOR UPDATE → is_visible=0)이 미커밋인 사이 옵션그룹 수정이 그룹 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 이름은 바뀌되 숨김이 유지된다")
    void groupUpdateWaitingOnHideKeepsHidden() throws Exception {
        MockHttpServletResponse response = updateWhileHideHoldsGroup(true);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(groupName()).isEqualTo(UPDATED_NAME);
        assertThat(groupVisible()).isZero();
    }

    @Test
    @DisplayName("G2 대조: 삭제 대역이 롤백하면 잠금 대기 뒤 옵션그룹 수정은 200이고, 이름이 바뀌며 그룹은 노출된 채 남는다")
    void groupUpdateWaitingOnRolledBackHideKeepsVisible() throws Exception {
        MockHttpServletResponse response = updateWhileHideHoldsGroup(false);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(groupName()).isEqualTo(UPDATED_NAME);
        assertThat(groupVisible()).isEqualTo(1);
    }

    private MockHttpServletResponse updateWhileHideHoldsGroup(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection hide = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            hide.setAutoCommit(false);
            lockGroupAndHide(hide);

            pending = executor.submit(this::updateGroup);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                hide.commit();
            } else {
                hide.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(hide);
            }
            hide.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse updateGroup() throws Exception {
        String body = "{\"shopId\":" + shopId + ",\"name\":\"" + UPDATED_NAME
            + "\",\"required\":false,\"multipleSelect\":false}";
        return mockMvc.perform(put(GROUP_PATH, optionGroupId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void lockGroupAndHide(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement(
                 "SELECT id FROM PRODUCT_OPTION_GROUP WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement(
                 "UPDATE PRODUCT_OPTION_GROUP SET is_visible = 0 WHERE id = ?")) {
            lock.setLong(1, optionGroupId);
            lock.executeQuery().close();
            update.setLong(1, optionGroupId);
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

    private String groupName() {
        return jdbc.queryForObject("SELECT name FROM PRODUCT_OPTION_GROUP WHERE id = ?", String.class, optionGroupId);
    }

    private Integer groupVisible() {
        return jdbc.queryForObject("SELECT is_visible FROM PRODUCT_OPTION_GROUP WHERE id = ?", Integer.class, optionGroupId);
    }
}
