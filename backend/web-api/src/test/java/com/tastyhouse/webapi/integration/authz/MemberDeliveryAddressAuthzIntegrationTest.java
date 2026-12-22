package com.tastyhouse.webapi.integration.authz;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberDeliveryAddressAuthzIntegrationTest extends IntegrationTestSupport {

    private static final String ADDRESS_PATH = "/api/members/v1/me/delivery-addresses/{id}";
    private static final String DEFAULT_PATH = "/api/members/v1/me/delivery-addresses/{id}/default";
    private static final String ORIGINAL_ROAD_ADDRESS = "서울특별시 종로구 테스트로 1";
    private static final String UPDATED_ROAD_ADDRESS = "부산광역시 해운대구 변경로 2";
    private static final double LATITUDE = 37.5;
    private static final double LONGITUDE = 127.0;

    private long ownerId;
    private long otherMemberId;
    private long ownerDefaultAddressId;
    private long ownerTargetAddressId;
    private long otherMemberDefaultAddressId;

    @BeforeEach
    void seedAddresses() {
        ownerId = fixtures.insertMember("address-authz-owner");
        otherMemberId = fixtures.insertMember("address-authz-other");
        ownerDefaultAddressId = fixtures.insertMemberDeliveryAddress(ownerId, null, LATITUDE, LONGITUDE);
        ownerTargetAddressId = fixtures.insertMemberDeliveryAddress(ownerId, null, LATITUDE, LONGITUDE);
        otherMemberDefaultAddressId = fixtures.insertMemberDeliveryAddress(otherMemberId, null, LATITUDE, LONGITUDE);
        markDefault(ownerDefaultAddressId);
        markDefault(otherMemberDefaultAddressId);
    }

    @Test
    @DisplayName("W1 다른 회원이 남의 배송지를 수정하면 403 MEMBER_DELIVERY_ADDRESS_ACCESS_DENIED이고 주소는 그대로다")
    void otherMemberCannotUpdateAddress() throws Exception {
        perform(updateAddress(), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("MEMBER_DELIVERY_ADDRESS_ACCESS_DENIED"));

        assertThat(roadAddressOf(ownerTargetAddressId)).isEqualTo(ORIGINAL_ROAD_ADDRESS);
    }

    @Test
    @DisplayName("W2 주인이 같은 수정 요청을 보내면 200이고 주소가 반영된다")
    void ownerUpdatesAddress() throws Exception {
        perform(updateAddress(), ownerId)
            .andExpect(status().isOk());

        assertThat(roadAddressOf(ownerTargetAddressId)).isEqualTo(UPDATED_ROAD_ADDRESS);
    }

    @Test
    @DisplayName("W3 다른 회원이 남의 배송지를 삭제하면 403 MEMBER_DELIVERY_ADDRESS_ACCESS_DENIED이고 행이 남는다")
    void otherMemberCannotDeleteAddress() throws Exception {
        perform(delete(ADDRESS_PATH, ownerTargetAddressId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("MEMBER_DELIVERY_ADDRESS_ACCESS_DENIED"));

        assertThat(addressCount(ownerTargetAddressId)).isEqualTo(1);
    }

    @Test
    @DisplayName("W4 주인이 자기 배송지를 삭제하면 200이고 행이 지워진다")
    void ownerDeletesAddress() throws Exception {
        perform(delete(ADDRESS_PATH, ownerTargetAddressId), ownerId)
            .andExpect(status().isOk());

        assertThat(addressCount(ownerTargetAddressId)).isZero();
    }

    @Test
    @DisplayName("W5 다른 회원이 남의 배송지를 기본으로 지정하면 403이고 요청자 본인의 기존 기본 배송지도 해제되지 않는다")
    void otherMemberCannotChangeDefault() throws Exception {
        perform(patch(DEFAULT_PATH, ownerTargetAddressId), otherMemberId)
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.errorCode").value("MEMBER_DELIVERY_ADDRESS_ACCESS_DENIED"));

        assertThat(isDefault(otherMemberDefaultAddressId)).isTrue();
        assertThat(isDefault(ownerDefaultAddressId)).isTrue();
        assertThat(isDefault(ownerTargetAddressId)).isFalse();
    }

    @Test
    @DisplayName("W6 주인이 자기 배송지를 기본으로 지정하면 200이고 대상만 기본이 된다")
    void ownerChangesDefault() throws Exception {
        perform(patch(DEFAULT_PATH, ownerTargetAddressId), ownerId)
            .andExpect(status().isOk());

        assertThat(isDefault(ownerTargetAddressId)).isTrue();
        assertThat(isDefault(ownerDefaultAddressId)).isFalse();
        assertThat(isDefault(otherMemberDefaultAddressId)).isTrue();
    }

    private MockHttpServletRequestBuilder updateAddress() {
        String body = """
            {"roadAddress":"%s","latitude":%s,"longitude":%s}""".formatted(UPDATED_ROAD_ADDRESS, LATITUDE, LONGITUDE);
        return put(ADDRESS_PATH, ownerTargetAddressId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body);
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, long memberId) throws Exception {
        return mockMvc.perform(request.header(HttpHeaders.AUTHORIZATION, tokens.bearer(tokens.member(memberId))));
    }

    private void markDefault(long addressId) {
        jdbc.update("UPDATE MEMBER_DELIVERY_ADDRESS SET is_default = 1 WHERE id = ?", addressId);
    }

    private String roadAddressOf(long addressId) {
        return jdbc.queryForObject("SELECT road_address FROM MEMBER_DELIVERY_ADDRESS WHERE id = ?", String.class, addressId);
    }

    private int addressCount(long addressId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM MEMBER_DELIVERY_ADDRESS WHERE id = ?", Integer.class, addressId);
    }

    private boolean isDefault(long addressId) {
        return jdbc.queryForObject("SELECT is_default FROM MEMBER_DELIVERY_ADDRESS WHERE id = ?", Boolean.class, addressId);
    }
}
