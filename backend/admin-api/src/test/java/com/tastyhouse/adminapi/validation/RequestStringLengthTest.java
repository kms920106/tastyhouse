package com.tastyhouse.adminapi.validation;

import java.util.stream.Stream;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.tastyhouse.adminapi.faq.adapter.in.web.request.FaqCategoryCreateRequest;
import com.tastyhouse.adminapi.faq.adapter.in.web.request.FaqCategoryUpdateRequest;
import com.tastyhouse.adminapi.faq.adapter.in.web.request.FaqCreateRequest;
import com.tastyhouse.adminapi.faq.adapter.in.web.request.FaqUpdateRequest;
import com.tastyhouse.adminapi.member.adapter.in.web.request.MemberWithdrawRequest;
import com.tastyhouse.adminapi.policy.adapter.in.web.request.PolicyCreateRequest;
import com.tastyhouse.adminapi.policy.adapter.in.web.request.PolicyUpdateRequest;
import com.tastyhouse.adminapi.product.adapter.in.web.request.ProductCategoryCreateRequest;
import com.tastyhouse.adminapi.product.adapter.in.web.request.ProductCreateRequest;
import com.tastyhouse.adminapi.product.adapter.in.web.request.ProductOptionCreateRequest;
import com.tastyhouse.adminapi.product.adapter.in.web.request.ProductOptionGroupCreateRequest;
import com.tastyhouse.adminapi.product.adapter.in.web.request.ProductUpdateRequest;
import com.tastyhouse.adminapi.rank.adapter.in.web.request.RankPrizeCreateRequest;
import com.tastyhouse.adminapi.rank.adapter.in.web.request.RankPrizeUpdateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopAmenityCategoryCreateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopAmenityCategoryUpdateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopChoiceCreateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopChoiceSaveRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopCreateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopFoodTypeCategoryCreateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopFoodTypeCategoryUpdateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopHygieneBadgeCreateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopImageChangeRejectRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopPhotoCategorySaveRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.ShopUpdateRequest;
import com.tastyhouse.adminapi.shop.adapter.in.web.request.TagCreateRequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class RequestStringLengthTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void openValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @ParameterizedTest(name = "{0}.{1} 최대 {2}자")
    @MethodSource("limitedFields")
    @DisplayName("컬럼 길이까지는 통과하고 한 글자라도 넘으면 거절한다")
    void limitsToColumnLength(Class<?> requestType, String field, int max) {
        assertThat(validator.validateValue(requestType, field, "가".repeat(max))).isEmpty();
        assertThat(validator.validateValue(requestType, field, "가".repeat(max + 1))).hasSize(1);
    }

    private static Stream<Arguments> limitedFields() {
        return Stream.of(
            arguments(FaqCategoryCreateRequest.class, "name", 100),
            arguments(FaqCategoryUpdateRequest.class, "name", 100),
            arguments(FaqCreateRequest.class, "question", 500),
            arguments(FaqUpdateRequest.class, "question", 500),
            arguments(MemberWithdrawRequest.class, "reasonDetail", 500),
            arguments(PolicyCreateRequest.class, "version", 20),
            arguments(PolicyCreateRequest.class, "title", 200),
            arguments(PolicyCreateRequest.class, "createdBy", 100),
            arguments(PolicyUpdateRequest.class, "title", 200),
            arguments(PolicyUpdateRequest.class, "updatedBy", 100),
            arguments(ProductCategoryCreateRequest.class, "name", 100),
            arguments(ProductCreateRequest.class, "name", 255),
            arguments(ProductCreateRequest.class, "description", 1000),
            arguments(ProductUpdateRequest.class, "name", 255),
            arguments(ProductUpdateRequest.class, "description", 1000),
            arguments(ProductOptionCreateRequest.class, "name", 100),
            arguments(ProductOptionGroupCreateRequest.class, "name", 100),
            arguments(ProductOptionGroupCreateRequest.class, "description", 500),
            arguments(RankPrizeCreateRequest.class, "name", 200),
            arguments(RankPrizeCreateRequest.class, "brand", 100),
            arguments(RankPrizeUpdateRequest.class, "name", 200),
            arguments(RankPrizeUpdateRequest.class, "brand", 100),
            arguments(ShopAmenityCategoryCreateRequest.class, "displayName", 100),
            arguments(ShopAmenityCategoryUpdateRequest.class, "displayName", 100),
            arguments(ShopChoiceCreateRequest.class, "title", 200),
            arguments(ShopChoiceSaveRequest.class, "title", 200),
            arguments(ShopCreateRequest.class, "name", 255),
            arguments(ShopCreateRequest.class, "roadAddress", 500),
            arguments(ShopCreateRequest.class, "lotAddress", 500),
            arguments(ShopCreateRequest.class, "phoneNumber", 20),
            arguments(ShopUpdateRequest.class, "name", 255),
            arguments(ShopUpdateRequest.class, "roadAddress", 500),
            arguments(ShopUpdateRequest.class, "lotAddress", 500),
            arguments(ShopUpdateRequest.class, "phoneNumber", 20),
            arguments(ShopFoodTypeCategoryCreateRequest.class, "displayName", 100),
            arguments(ShopFoodTypeCategoryUpdateRequest.class, "displayName", 100),
            arguments(ShopHygieneBadgeCreateRequest.class, "lastInspectionMonth", 7),
            arguments(ShopImageChangeRejectRequest.class, "reason", 500),
            arguments(ShopPhotoCategorySaveRequest.class, "name", 100),
            arguments(TagCreateRequest.class, "tagName", 255)
        );
    }
}
