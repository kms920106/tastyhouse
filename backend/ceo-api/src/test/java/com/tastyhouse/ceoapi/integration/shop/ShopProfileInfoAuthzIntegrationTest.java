package com.tastyhouse.ceoapi.integration.shop;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.ceoapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ShopProfileInfoAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String ORIGIN_PATH = "/api/shops/v1/{id}/origin";
    private static final String INTRODUCTION_PATH = "/api/shops/v1/{id}/introduction";
    private static final String CONVENIENCE_INFO_PATH = "/api/shops/v1/{id}/convenience-info";
    private static final String ORDER_NOTICE_PATH = "/api/shops/v1/{id}/order-notice";
    private static final String ORIGIN_CONTENT = "돼지고기: 국내산";
    private static final String ORIGIN_BODY = "{\"sourceType\":\"DIRECT\",\"content\":\"" + ORIGIN_CONTENT + "\"}";
    private static final String INTRODUCTION_MESSAGE = "20년 전통의 국밥집입니다";
    private static final String INTRODUCTION_BODY = "{\"message\":\"" + INTRODUCTION_MESSAGE + "\"}";
    private static final String CONVENIENCE_INFO_BODY =
        "{\"parkingAvailable\":true,\"parkingPaid\":false,\"valetAvailable\":false,\"valetPaid\":false}";
    private static final String ORDER_NOTICE_CONTENT = "포장 시 용기 지참";
    private static final String ORDER_NOTICE_BODY = "{\"content\":\"" + ORDER_NOTICE_CONTENT + "\"}";

    private long ownerCeoId;
    private long otherCeoId;
    private long shopId;

    @BeforeEach
    void seedShops() {
        ownerCeoId = fixtures.insertCeo("profile-info-authz-ceo-p");
        otherCeoId = fixtures.insertCeo("profile-info-authz-ceo-q");
        shopId = fixtures.insertShop(ownerCeoId, "가게 정보 인가 통합 테스트 가게 1");
        fixtures.insertShop(otherCeoId, "가게 정보 인가 통합 테스트 가게 2");
    }

    @Test
    @DisplayName("F1 다른 점주가 남의 가게 원산지를 바꾸면 403 SHOP_ACCESS_DENIED이고 원산지가 0행이며 이력이 없다")
    void otherOwnerCannotUpdateOrigin() throws Exception {
        send(ORIGIN_PATH, ORIGIN_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_ORIGIN_INFO")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("F2 가게 점주가 원산지를 바꾸면 200이고 1행이 생기며 ORIGIN_INFO UPDATE 이력이 1행 남는다")
    void ownerUpdatesOrigin() throws Exception {
        send(ORIGIN_PATH, ORIGIN_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT source_type, content FROM SHOP_ORIGIN_INFO WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("source_type")).isEqualTo("DIRECT");
        assertThat(rows.get(0).get("content")).isEqualTo(ORIGIN_CONTENT);
        assertSingleChangeHistory("ORIGIN_INFO", "UPDATE");
    }

    @Test
    @DisplayName("F3 다른 점주가 남의 가게 사장님 소개를 바꾸면 403 SHOP_ACCESS_DENIED이고 소개가 0행이며 이력이 없다")
    void otherOwnerCannotUpdateIntroduction() throws Exception {
        send(INTRODUCTION_PATH, INTRODUCTION_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_OWNER_MESSAGE_HISTORY")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("F4 가게 점주가 사장님 소개를 바꾸면 200이고 1행이 생기며 INTRODUCTION UPDATE 이력이 1행 남는다")
    void ownerUpdatesIntroduction() throws Exception {
        send(INTRODUCTION_PATH, INTRODUCTION_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT message FROM SHOP_OWNER_MESSAGE_HISTORY WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("message")).isEqualTo(INTRODUCTION_MESSAGE);
        assertSingleChangeHistory("INTRODUCTION", "UPDATE");
    }

    @Test
    @DisplayName("F5 다른 점주가 남의 가게 편의정보를 바꾸면 403 SHOP_ACCESS_DENIED이고 편의정보가 0행이며 이력이 없다")
    void otherOwnerCannotUpdateConvenienceInfo() throws Exception {
        send(CONVENIENCE_INFO_PATH, CONVENIENCE_INFO_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_CONVENIENCE_INFO")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("F6 가게 점주가 편의정보를 바꾸면 200이고 주차 가능 1행이 생기며 CONVENIENCE_INFO UPDATE 이력이 1행 남는다")
    void ownerUpdatesConvenienceInfo() throws Exception {
        send(CONVENIENCE_INFO_PATH, CONVENIENCE_INFO_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Integer> parkingAvailable = jdbc.queryForList(
            "SELECT is_parking_available FROM SHOP_CONVENIENCE_INFO WHERE shop_id = ?", Integer.class, shopId);
        assertThat(parkingAvailable).containsExactly(1);
        assertSingleChangeHistory("CONVENIENCE_INFO", "UPDATE");
    }

    @Test
    @DisplayName("F7 다른 점주가 남의 가게 주문 안내를 바꾸면 403 SHOP_ACCESS_DENIED이고 주문 안내가 0행이며 이력이 없다")
    void otherOwnerCannotUpsertOrderNotice() throws Exception {
        send(ORDER_NOTICE_PATH, ORDER_NOTICE_BODY, tokens.ceo(otherCeoId))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("SHOP_ACCESS_DENIED"));

        assertThat(shopRowCount("SHOP_ORDER_NOTICE")).isZero();
        assertNoChangeHistory();
    }

    @Test
    @DisplayName("F8 가게 점주가 주문 안내를 바꾸면 200이고 1행이 생긴다")
    void ownerUpsertsOrderNotice() throws Exception {
        send(ORDER_NOTICE_PATH, ORDER_NOTICE_BODY, tokens.ceo(ownerCeoId))
            .andExpect(status().isOk());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT content FROM SHOP_ORDER_NOTICE WHERE shop_id = ?", shopId);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("content")).isEqualTo(ORDER_NOTICE_CONTENT);
    }

    private ResultActions send(String path, String body, String token) throws Exception {
        return mockMvc.perform(put(path, shopId)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(token))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private int shopRowCount(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE shop_id = ?", Integer.class, shopId);
        return count == null ? 0 : count;
    }

    private void assertNoChangeHistory() {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", Integer.class, shopId);
        assertThat(count).isZero();
    }

    private void assertSingleChangeHistory(String changeType, String actionType) {
        List<Map<String, Object>> histories = jdbc.queryForList(
            "SELECT change_type, action_type, actor_type, actor_id FROM SHOP_CHANGE_HISTORY WHERE shop_id = ?", shopId);
        assertThat(histories).hasSize(1);
        Map<String, Object> history = histories.get(0);
        assertThat(history.get("change_type")).isEqualTo(changeType);
        assertThat(history.get("action_type")).isEqualTo(actionType);
        assertThat(history.get("actor_type")).isEqualTo("CEO");
        assertThat(((Number) history.get("actor_id")).longValue()).isEqualTo(ownerCeoId);
    }
}
