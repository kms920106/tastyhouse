package com.tastyhouse.webapi.integration.order;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.webapi.integration.support.OrderCreateBody;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ScheduledOrderAvailabilityIntegrationTest extends IntegrationTestSupport {

    private static final String ORDER_PATH = "/api/orders/v1";
    private static final String SLOT_PATH = "/api/shops/v1/{id}/scheduled-order-slots";
    private static final String ORDER_METHOD_PATH = "/api/shops/v1/{id}/order-methods";
    private static final String TAKEOUT = "TAKEOUT";
    private static final String TABLE = "TABLE";
    private static final String DELIVERY = "DELIVERY";
    private static final int PRICE = 10_000;
    private static final int HALF_WINDOW_MINUTES = 30;

    private long memberId;
    private long shopId;
    private long productId;
    private LocalDateTime now;

    @BeforeEach
    void seedScheduledOrderShop() {
        now = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES);
        memberId = fixtures.insertMember("scheduled-member");
        shopId = fixtures.insertShop("예약주문 판정 시각 테스트 가게");
        fixtures.insertDailyOpen24Hours(shopId);
        fixtures.setScheduledOrderEnabled(shopId, true);
        fixtures.insertShopOrderMethod(shopId, TAKEOUT);
        productId = fixtures.insertProduct(shopId, "예약주문 메뉴", PRICE);
        fixtures.insertProductPrice(productId, PRICE);
    }

    @Test
    @DisplayName("S1 지금이 휴게시간이어도 조회한 수령 시각으로 포장 예약주문이 접수된다")
    void scheduledOrderDuringBreakIsAccepted() throws Exception {
        insertBreakAroundNow();
        LocalDateTime scheduledAt = findThirdTakeoutSlot();

        placeOrder(TAKEOUT, scheduledAt).andExpect(status().isOk());

        assertThat(jdbc.queryForObject("SELECT scheduled_at FROM ORDERS WHERE member_id = ?", LocalDateTime.class, memberId))
            .isEqualTo(scheduledAt);
    }

    @Test
    @DisplayName("S2 대조: 지금이 휴게시간이면 즉시 주문은 400 SHOP_NOT_ORDERABLE이고 주문이 없다")
    void immediateOrderDuringBreakIsRejected() throws Exception {
        insertBreakAroundNow();

        expectRejected(placeOrder(TAKEOUT, null), "SHOP_NOT_ORDERABLE");

        assertThat(countOrders()).isZero();
    }

    @Test
    @DisplayName("S3 지금 전체 임시중지 중이면 즉시 주문은 거절되지만 중지가 끝난 뒤 수령 시각의 예약주문은 접수된다")
    void scheduledOrderDuringShopSuspensionIsAccepted() throws Exception {
        insertSuspensionAroundNow(null);
        expectRejected(placeOrder(TAKEOUT, null), "SHOP_NOT_ORDERABLE");

        placeOrder(TAKEOUT, findThirdTakeoutSlot()).andExpect(status().isOk());

        assertThat(countOrders()).isOne();
    }

    @Test
    @DisplayName("S4 지금 포장만 임시중지 중이면 즉시 주문은 거절되지만 중지가 끝난 뒤 수령 시각의 예약주문은 접수된다")
    void scheduledOrderDuringOrderMethodSuspensionIsAccepted() throws Exception {
        insertSuspensionAroundNow(TAKEOUT);
        expectRejected(placeOrder(TAKEOUT, null), "SHOP_ORDER_METHOD_SUSPENDED");

        placeOrder(TAKEOUT, findThirdTakeoutSlot()).andExpect(status().isOk());

        assertThat(countOrders()).isOne();
    }

    @Test
    @DisplayName("S5 지금은 영업 중이어도 수령 시각이 휴게시간이 되면 400 ORDER_SCHEDULED_AT_UNAVAILABLE이고 주문이 늘지 않는다")
    void scheduledOrderInsideBreakIsRejected() throws Exception {
        LocalDateTime scheduledAt = findThirdTakeoutSlot();
        placeOrder(TAKEOUT, scheduledAt).andExpect(status().isOk());
        fixtures.insertDailyBreakTime(
            shopId, scheduledAt.toLocalTime(), scheduledAt.plusMinutes(HALF_WINDOW_MINUTES).toLocalTime()
        );

        expectRejected(placeOrder(TAKEOUT, scheduledAt), "ORDER_SCHEDULED_AT_UNAVAILABLE");

        assertThat(countOrders()).isOne();
    }

    @Test
    @DisplayName("S6 휴게시간 중 가게가 예약주문을 끄면 400 SHOP_SCHEDULED_ORDER_DISABLED이고 주문이 없다")
    void scheduledOrderAfterDisabledIsRejected() throws Exception {
        insertBreakAroundNow();
        LocalDateTime scheduledAt = findThirdTakeoutSlot();
        fixtures.setScheduledOrderEnabled(shopId, false);

        expectRejected(placeOrder(TAKEOUT, scheduledAt), "SHOP_SCHEDULED_ORDER_DISABLED");

        assertThat(countOrders()).isZero();
    }

    @Test
    @DisplayName("S7 노출정지된 가게의 예약주문은 404 SHOP_NOT_FOUND이고 주문이 없다")
    void scheduledOrderToHiddenShopIsRejected() throws Exception {
        LocalDateTime scheduledAt = findThirdTakeoutSlot();
        fixtures.setShopHidden(shopId);

        placeOrder(TAKEOUT, scheduledAt)
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.errorCode").value("SHOP_NOT_FOUND"));

        assertThat(countOrders()).isZero();
    }

    @Test
    @DisplayName("S8 휴게시간 중 매장 주문에 수령 시각을 보내면 400 ORDER_SCHEDULE_METHOD_NOT_SUPPORTED이고 주문이 없다")
    void scheduledTableOrderIsRejected() throws Exception {
        insertBreakAroundNow();
        fixtures.insertShopOrderMethod(shopId, TABLE);

        expectRejected(placeOrder(TABLE, findThirdTakeoutSlot()), "ORDER_SCHEDULE_METHOD_NOT_SUPPORTED");

        assertThat(countOrders()).isZero();
    }

    @Test
    @DisplayName("S9 휴게시간 중 배정되지 않은 배달로 예약주문하면 400 SHOP_ORDER_METHOD_NOT_SUPPORTED이고 주문이 없다")
    void scheduledOrderWithUnassignedMethodIsRejected() throws Exception {
        insertBreakAroundNow();

        expectRejected(placeOrder(DELIVERY, findThirdTakeoutSlot()), "SHOP_ORDER_METHOD_NOT_SUPPORTED");

        assertThat(countOrders()).isZero();
    }

    @Test
    @DisplayName("S10 휴게시간 중 주문방법 조회는 포장을 지금은 불가·예약은 가능으로, 매장을 예약 불가로 알려 준다")
    void orderMethodsExposeScheduledOrderable() throws Exception {
        insertBreakAroundNow();
        fixtures.insertShopOrderMethod(shopId, TABLE);

        mockMvc.perform(get(ORDER_METHOD_PATH, shopId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.orderMethods[?(@.code == 'TAKEOUT')].orderable").value(contains(false)))
            .andExpect(jsonPath("$.data.orderMethods[?(@.code == 'TAKEOUT')].scheduledOrderable").value(contains(true)))
            .andExpect(jsonPath("$.data.orderMethods[?(@.code == 'TABLE')].scheduledOrderable").value(contains(false)));
    }

    @Test
    @DisplayName("S11 지금과 수령 시각이 모두 휴게시간이면 400 ORDER_SCHEDULED_AT_UNAVAILABLE이고 주문이 늘지 않는다")
    void scheduledOrderWhenNowAndSlotAreInBreakIsRejected() throws Exception {
        LocalDateTime scheduledAt = findThirdTakeoutSlot();
        placeOrder(TAKEOUT, scheduledAt).andExpect(status().isOk());
        fixtures.insertDailyBreakTime(
            shopId,
            now.minusMinutes(HALF_WINDOW_MINUTES).toLocalTime(),
            scheduledAt.plusMinutes(HALF_WINDOW_MINUTES).toLocalTime()
        );

        expectRejected(placeOrder(TAKEOUT, scheduledAt), "ORDER_SCHEDULED_AT_UNAVAILABLE");

        assertThat(countOrders()).isOne();
    }

    private void insertBreakAroundNow() {
        fixtures.insertDailyBreakTime(
            shopId,
            now.minusMinutes(HALF_WINDOW_MINUTES).toLocalTime(),
            now.plusMinutes(HALF_WINDOW_MINUTES).toLocalTime()
        );
    }

    private void insertSuspensionAroundNow(String orderMethod) {
        fixtures.insertShopSuspension(
            shopId, orderMethod, now.minusMinutes(HALF_WINDOW_MINUTES), now.plusMinutes(HALF_WINDOW_MINUTES)
        );
    }

    private LocalDateTime findThirdTakeoutSlot() throws Exception {
        String response = mockMvc.perform(get(SLOT_PATH, shopId).param("orderMethod", TAKEOUT))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return LocalDateTime.parse(JsonPath.read(response, "$.data.slots[2].startAt"));
    }

    private ResultActions placeOrder(String orderMethod, LocalDateTime scheduledAt) throws Exception {
        OrderCreateBody body = OrderCreateBody.singleProduct(shopId, orderMethod, productId, PRICE, null, 0, 0)
            .withScheduledAt(scheduledAt);
        return mockMvc.perform(post(ORDER_PATH)
            .header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId)))
            .contentType(MediaType.APPLICATION_JSON)
            .content(body.toJson()));
    }

    private void expectRejected(ResultActions result, String errorCode) throws Exception {
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value(errorCode));
    }

    private int countOrders() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ORDERS WHERE member_id = ?", Integer.class, memberId);
    }
}
