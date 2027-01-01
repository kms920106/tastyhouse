package com.tastyhouse.webapi.integration.member;

import java.util.List;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import com.tastyhouse.webapi.integration.support.IntegrationTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class MemberDeliveryAddressDefaultUniqueIntegrationTest extends IntegrationTestSupport {

    private static final String ADDRESSES_PATH = "/api/members/v1/me/delivery-addresses";
    private static final String DEFAULT_PATH = ADDRESSES_PATH + "/{id}/default";
    private static final String UNIQUE_KEY = "uk_member_delivery_address_default";

    private long memberId;
    private long defaultAddressId;
    private String bearer;

    @BeforeEach
    void seedDefaultAddress() {
        memberId = fixtures.insertMember("default-address-unique-member");
        defaultAddressId = insertDefaultAddress(memberId);
        bearer = tokens.bearer(tokens.member(memberId));
    }

    @Test
    @DisplayName("U1 기본 배송지가 있는 회원에 기본 행을 직접 INSERT하면 uk_member_delivery_address_default 위반이고 기본은 그대로 1건이다")
    void insertingSecondDefaultIsRejected() {
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO MEMBER_DELIVERY_ADDRESS (member_id, road_address, latitude, longitude, is_default, created_at, updated_at) "
                + "VALUES (?, '서울특별시 종로구 테스트로 2', 37.51, 127.01, 1, NOW(), NOW())", memberId))
            .isInstanceOf(DuplicateKeyException.class)
            .hasMessageContaining(UNIQUE_KEY);

        assertThat(defaultAddressIds(memberId)).containsExactly(defaultAddressId);
    }

    @Test
    @DisplayName("U2 같은 회원의 일반 주소를 기본으로 직접 UPDATE하면 uk_member_delivery_address_default 위반이고 기본은 그대로 1건이다")
    void updatingSecondAddressToDefaultIsRejected() {
        long otherAddressId = fixtures.insertMemberDeliveryAddress(memberId, null, 37.51, 127.01);

        assertThatThrownBy(() -> jdbc.update(
            "UPDATE MEMBER_DELIVERY_ADDRESS SET is_default = 1 WHERE id = ?", otherAddressId))
            .isInstanceOf(DuplicateKeyException.class)
            .hasMessageContaining(UNIQUE_KEY);

        assertThat(defaultAddressIds(memberId)).containsExactly(defaultAddressId);
    }

    @Test
    @DisplayName("U3 대조: 같은 회원의 일반 주소 2건과 다른 회원의 기본 1건은 모두 저장된다")
    void nonDefaultAddressesAndOtherMemberDefaultAreAllowed() {
        fixtures.insertMemberDeliveryAddress(memberId, null, 37.51, 127.01);
        fixtures.insertMemberDeliveryAddress(memberId, null, 37.52, 127.02);
        long otherMemberId = fixtures.insertMember("default-address-unique-other-member");
        long otherDefaultAddressId = insertDefaultAddress(otherMemberId);

        assertThat(jdbc.queryForObject(
            "SELECT COUNT(*) FROM MEMBER_DELIVERY_ADDRESS WHERE member_id = ?", Integer.class, memberId)).isEqualTo(3);
        assertThat(defaultAddressIds(memberId)).containsExactly(defaultAddressId);
        assertThat(defaultAddressIds(otherMemberId)).containsExactly(otherDefaultAddressId);
    }

    @Test
    @DisplayName("U4 기본 배송지가 있는 회원이 새 주소를 기본으로 등록하면 200이고, 기존 기본은 해제되어 기본은 새 주소 하나다")
    void creatingDefaultAddressReplacesExistingDefault() throws Exception {
        String body = mockMvc.perform(post(ADDRESSES_PATH)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"roadAddress": "서울특별시 종로구 테스트로 2", "latitude": 37.51, "longitude": 127.01, "isDefault": true}
                    """))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
        long createdAddressId = JsonPath.<Number>read(body, "$.data").longValue();

        assertThat(createdAddressId).isNotEqualTo(defaultAddressId);
        assertThat(defaultAddressIds(memberId)).containsExactly(createdAddressId);
    }

    @Test
    @DisplayName("U5 이미 기본인 주소를 다시 기본으로 지정하면 200이고 기본은 그대로 1건이다")
    void changingDefaultToCurrentDefaultKeepsIt() throws Exception {
        mockMvc.perform(patch(DEFAULT_PATH, defaultAddressId)
                .header(HttpHeaders.AUTHORIZATION, bearer))
            .andExpect(status().isOk());

        assertThat(defaultAddressIds(memberId)).containsExactly(defaultAddressId);
    }

    private long insertDefaultAddress(long targetMemberId) {
        long addressId = fixtures.insertMemberDeliveryAddress(targetMemberId, null, 37.5, 127.0);
        jdbc.update("UPDATE MEMBER_DELIVERY_ADDRESS SET is_default = 1 WHERE id = ?", addressId);
        return addressId;
    }

    private List<Long> defaultAddressIds(long targetMemberId) {
        return jdbc.queryForList(
            "SELECT id FROM MEMBER_DELIVERY_ADDRESS WHERE member_id = ? AND is_default = 1", Long.class, targetMemberId);
    }
}
