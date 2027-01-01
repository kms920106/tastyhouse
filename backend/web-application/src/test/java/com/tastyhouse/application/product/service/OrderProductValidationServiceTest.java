package com.tastyhouse.application.product.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.tastyhouse.domain.exception.BusinessException;
import com.tastyhouse.domain.file.vo.UploadedFileId;
import com.tastyhouse.domain.product.model.CupDepositPolicy;
import com.tastyhouse.domain.product.model.OrderLineOptionSelection;
import com.tastyhouse.domain.product.model.OrderLineSelection;
import com.tastyhouse.domain.product.model.OrderProductOptionSnapshot;
import com.tastyhouse.domain.product.model.OrderProductSnapshot;
import com.tastyhouse.domain.product.model.Product;
import com.tastyhouse.domain.product.model.ProductExposureCalculator;
import com.tastyhouse.domain.product.model.ProductExposureHour;
import com.tastyhouse.domain.product.model.ProductImage;
import com.tastyhouse.domain.product.model.ProductOption;
import com.tastyhouse.domain.product.model.ProductOptionGroup;
import com.tastyhouse.domain.product.model.ProductOptionGroupType;
import com.tastyhouse.domain.product.model.ProductPrice;
import com.tastyhouse.domain.product.vo.ProductDiscountInfo;
import com.tastyhouse.domain.product.vo.ProductId;
import com.tastyhouse.domain.product.vo.ProductOptionGroupId;
import com.tastyhouse.domain.product.vo.ProductOptionId;
import com.tastyhouse.domain.product.vo.ProductPriceId;
import com.tastyhouse.domain.shared.model.OrderMethod;
import com.tastyhouse.domain.shop.vo.ShopId;
import com.tastyhouse.application.product.port.out.write.ProductExposureHourLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductExposureHourSavePort;
import com.tastyhouse.application.product.port.out.write.ProductImageLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductImageSavePort;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupSavePort;
import com.tastyhouse.application.product.port.out.write.ProductOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionSavePort;
import com.tastyhouse.application.product.port.out.write.ProductPriceLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceSavePort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shared.exception.WebErrorCode;
import com.tastyhouse.testsupport.product.service.FakeProductOptionGroupLinkPersistence;
import com.tastyhouse.testsupport.product.service.StubProductPersistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderProductValidationServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 1, 12, 0);
    private static final long PRODUCT_ID = 10L;
    private static final long REQUIRED_GROUP = 100L;
    private static final long DEPOSIT_GROUP = 300L;

    @Test
    @DisplayName("★ 필수 옵션그룹을 비운 주문은 거부한다 — 서버가 처음으로 이 계약을 강제한다")
    void validate_requiredGroupNotSelected_rejected() {
        Fixture fixture = requiredGroupFixture();

        assertThatThrownBy(() -> fixture.validate(List.of()))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(WebErrorCode.ORDER_OPTION_SELECT_COUNT_INVALID);
    }

    @Test
    @DisplayName("필수 옵션그룹을 채우면 통과한다")
    void validate_requiredGroupSelected_passes() {
        Fixture fixture = requiredGroupFixture();

        assertThatCode(() -> fixture.validate(List.of(option(REQUIRED_GROUP, 101L))))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ minSelect 미달은 거부한다")
    void validate_belowMinSelect_rejected() {
        Fixture fixture = new Fixture();
        fixture.addProduct();
        fixture.addGroup(200L, false, 2, 3);
        fixture.addOption(201L, 200L);
        fixture.addOption(202L, 200L);

        assertThatThrownBy(() -> fixture.validate(List.of(option(200L, 201L))))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(WebErrorCode.ORDER_OPTION_SELECT_COUNT_INVALID);
    }

    @Test
    @DisplayName("★ maxSelect 초과는 거부한다")
    void validate_aboveMaxSelect_rejected() {
        Fixture fixture = new Fixture();
        fixture.addProduct();
        fixture.addGroup(200L, false, 0, 1);
        fixture.addOption(201L, 200L);
        fixture.addOption(202L, 200L);

        assertThatThrownBy(() -> fixture.validate(List.of(option(200L, 201L), option(200L, 202L))))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(WebErrorCode.ORDER_OPTION_SELECT_COUNT_INVALID);
    }

    @Test
    @DisplayName("경계값(min·max와 정확히 같은 개수)은 통과한다")
    void validate_boundaryCounts_pass() {
        Fixture fixture = new Fixture();
        fixture.addProduct();
        fixture.addGroup(200L, false, 2, 2);
        fixture.addOption(201L, 200L);
        fixture.addOption(202L, 200L);

        assertThatCode(() -> fixture.validate(List.of(option(200L, 201L), option(200L, 202L))))
            .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("선택하지 않은 비필수 그룹에는 minSelect 하한을 적용하지 않는다 — '고르지 않음'이 유효하다")
    void validate_optionalGroupNotSelected_passes() {
        Fixture fixture = new Fixture();
        fixture.addProduct();
        fixture.addGroup(200L, false, 2, 3);
        fixture.addOption(201L, 200L);

        assertThatCode(() -> fixture.validate(List.of())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 숨긴 옵션을 실은 주문은 거부한다 — 존재 여부를 노출하지 않도록 NOT_FOUND로 답한다")
    void validate_hiddenOption_rejected() {
        Fixture fixture = requiredGroupFixture();
        fixture.options.get(101L).hide();

        assertThatThrownBy(() -> fixture.validate(List.of(option(REQUIRED_GROUP, 101L))))
            .isInstanceOf(ResourceNotFoundException.class)
            .extracting("errorCode")
            .isEqualTo(WebErrorCode.ORDER_OPTION_NOT_FOUND);
    }

    @Test
    @DisplayName("★ 품절 옵션을 실은 주문은 거부한다")
    void validate_soldOutOption_rejected() {
        Fixture fixture = requiredGroupFixture();
        fixture.options.get(101L).markSoldOut();

        assertThatThrownBy(() -> fixture.validate(List.of(option(REQUIRED_GROUP, 101L))))
            .isInstanceOf(BusinessException.class)
            .extracting("errorCode")
            .isEqualTo(WebErrorCode.ORDER_PRODUCT_SOLD_OUT);
    }

    @Test
    @DisplayName("숨긴 옵션그룹은 선택하지 않아도 통과한다 — 손님 메뉴판에 없기 때문이다")
    void validate_hiddenRequiredGroup_ignored() {
        Fixture fixture = requiredGroupFixture();
        fixture.groups.get(REQUIRED_GROUP).hide();

        assertThatCode(() -> fixture.validate(List.of())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("★ 보증금은 클라이언트 값이 아니라 옵션의 cupCount × 300원에서 나온다")
    void validate_depositAmountComesFromCupCount() {
        Fixture fixture = new Fixture();
        fixture.addProduct();
        fixture.addGroup(DEPOSIT_GROUP, false, 0, 1, ProductOptionGroupType.CUP_DEPOSIT);
        fixture.addDepositOption(301L, 2, null);

        List<OrderProductSnapshot> snapshots = fixture.validate(List.of(option(DEPOSIT_GROUP, 301L)));

        OrderProductOptionSnapshot option = snapshots.getFirst().options().getFirst();
        assertThat(option.optionGroupType()).isEqualTo("CUP_DEPOSIT");
        assertThat(option.cupCount()).isEqualTo(2);
        assertThat(option.depositAmount()).isEqualTo(600);
    }

    @Test
    @DisplayName("★ 개인컵 옵션은 보증금이 0이고 할인 금액만 갖는다 — 보증금이 아니라 할인 축이다")
    void validate_personalCupOption_hasNoDeposit() {
        Fixture fixture = new Fixture();
        fixture.addProduct();
        fixture.addGroup(DEPOSIT_GROUP, false, 0, 1, ProductOptionGroupType.CUP_DEPOSIT);
        fixture.addDepositOption(302L, null, 300);

        List<OrderProductSnapshot> snapshots = fixture.validate(List.of(option(DEPOSIT_GROUP, 302L)));

        OrderProductOptionSnapshot option = snapshots.getFirst().options().getFirst();
        assertThat(option.depositAmount()).isZero();
        assertThat(option.personalCupDiscountAmount()).isEqualTo(300);
    }

    @Test
    @DisplayName("일반 옵션은 보증금이 0이다 — 기존 주문 동작이 그대로 유지된다")
    void validate_normalOption_hasNoDeposit() {
        Fixture fixture = requiredGroupFixture();

        List<OrderProductSnapshot> snapshots = fixture.validate(List.of(option(REQUIRED_GROUP, 101L)));

        OrderProductOptionSnapshot option = snapshots.getFirst().options().getFirst();
        assertThat(option.optionGroupType()).isEqualTo("NORMAL");
        assertThat(option.depositAmount()).isZero();
        assertThat(option.cupCount()).isNull();
    }

    @Test
    @DisplayName("★ 가격 행이 없는 메뉴는 정가로 결제하지 않고 PRODUCT_PRICE_NOT_FOUND로 거절한다")
    void validate_withoutPriceRow_isRejected() {
        Fixture fixture = new Fixture();
        fixture.addProductWithoutPrice();

        assertThatThrownBy(() -> fixture.validate(List.of()))
            .isInstanceOf(ResourceNotFoundException.class)
            .extracting("errorCode")
            .isEqualTo(ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND);
    }

    @Test
    @DisplayName("배달 주문은 배달가를 단가로 삼는다")
    void validate_delivery_usesDeliveryPrice() {
        Fixture fixture = new Fixture();
        fixture.addProductWithoutPrice();
        fixture.addPrice(500L, null, 9000, 7000, 0);

        OrderProductSnapshot snapshot = fixture.validate(List.of(), null, OrderMethod.DELIVERY).getFirst();

        assertThat(snapshot.originalPrice()).isEqualTo(9000);
    }

    @Test
    @DisplayName("포장 주문은 픽업가를 단가로 삼는다")
    void validate_takeout_usesPickupPrice() {
        Fixture fixture = new Fixture();
        fixture.addProductWithoutPrice();
        fixture.addPrice(500L, null, 9000, 7000, 0);

        OrderProductSnapshot snapshot = fixture.validate(List.of(), null, OrderMethod.TAKEOUT).getFirst();

        assertThat(snapshot.originalPrice()).isEqualTo(7000);
    }

    @Test
    @DisplayName("priceId를 지정하지 않으면 기본 가격 행(sort 최소)을 쓴다")
    void validate_withoutPriceId_usesDefaultPriceRow() {
        Fixture fixture = new Fixture();
        fixture.addProductWithoutPrice();
        fixture.addPrice(501L, "곱빼기", 12000, null, 1);
        fixture.addPrice(500L, "보통", 9000, null, 0);

        OrderProductSnapshot snapshot = fixture.validate(List.of(), null, OrderMethod.DELIVERY).getFirst();

        assertThat(snapshot.originalPrice()).isEqualTo(9000);
        assertThat(snapshot.priceName()).isEqualTo("보통");
    }

    @Test
    @DisplayName("priceId를 지정하면 그 가격 행의 가격·가격명이 스냅샷에 박제된다")
    void validate_withPriceId_usesThatRow() {
        Fixture fixture = new Fixture();
        fixture.addProductWithoutPrice();
        fixture.addPrice(500L, "보통", 9000, null, 0);
        fixture.addPrice(501L, "곱빼기", 12000, null, 1);

        OrderProductSnapshot snapshot = fixture.validate(List.of(), 501L, OrderMethod.DELIVERY).getFirst();

        assertThat(snapshot.originalPrice()).isEqualTo(12000);
        assertThat(snapshot.priceName()).isEqualTo("곱빼기");
    }

    @Test
    @DisplayName("다른 메뉴의 가격 행 id를 실어 보내면 거절된다 — 저가 가격 주입 차단")
    void validate_withForeignPriceId_isRejected() {
        Fixture fixture = new Fixture();
        fixture.addProductWithoutPrice();
        fixture.addPrice(500L, null, 9000, null, 0);

        assertThatThrownBy(() -> fixture.validate(List.of(), 999L, OrderMethod.DELIVERY))
            .isInstanceOf(ResourceNotFoundException.class)
            .satisfies(thrown -> assertThat(((ResourceNotFoundException) thrown).getErrorCode())
                .isEqualTo(ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND));
    }

    @Test
    @DisplayName("★ 할인가가 픽업가보다 크면 포장 주문에는 할인가를 적용하지 않고 배달 주문에는 적용한다")
    void validate_discountAbovePickupPrice_appliesOnlyToDelivery() {
        Fixture fixture = new Fixture();
        fixture.addDiscountedProductWithoutPrice(10000, 8000);
        fixture.addPrice(500L, null, 10000, 7000, 0);

        OrderProductSnapshot takeout = fixture.validate(List.of(), null, OrderMethod.TAKEOUT).getFirst();
        OrderProductSnapshot delivery = fixture.validate(List.of(), null, OrderMethod.DELIVERY).getFirst();

        assertThat(takeout.originalPrice()).isEqualTo(7000);
        assertThat(takeout.discountPrice()).isNull();
        assertThat(takeout.effectivePrice()).isEqualTo(7000);
        assertThat(delivery.originalPrice()).isEqualTo(10000);
        assertThat(delivery.discountPrice()).isEqualTo(8000);
    }

    @Test
    @DisplayName("★ 할인가보다 싼 가격 행을 고른 배달 주문에는 할인가를 적용하지 않는다")
    void validate_discountAboveSelectedRow_isNotApplied() {
        Fixture fixture = new Fixture();
        fixture.addDiscountedProductWithoutPrice(10000, 8000);
        fixture.addPrice(500L, "보통", 10000, null, 0);
        fixture.addPrice(501L, "소", 7000, null, 1);

        OrderProductSnapshot snapshot = fixture.validate(List.of(), 501L, OrderMethod.DELIVERY).getFirst();

        assertThat(snapshot.originalPrice()).isEqualTo(7000);
        assertThat(snapshot.discountPrice()).isNull();
    }

    private static Fixture requiredGroupFixture() {
        Fixture fixture = new Fixture();
        fixture.addProduct();
        fixture.addGroup(REQUIRED_GROUP, true, 1, 1);
        fixture.addOption(101L, REQUIRED_GROUP);
        return fixture;
    }

    private static OrderLineOptionSelection option(Long groupId, Long optionId) {
        return OrderLineOptionSelection.of(groupId, optionId);
    }

    private static final class Fixture {

        private final Map<Long, Product> products = new LinkedHashMap<>();
        private final Map<Long, ProductOptionGroup> groups = new LinkedHashMap<>();
        private final Map<Long, ProductOption> options = new LinkedHashMap<>();
        private final FakeProductOptionGroupLinkPersistence links = new FakeProductOptionGroupLinkPersistence();
        private final MapProductPricePersistence prices = new MapProductPricePersistence();
        private final OrderProductValidationService service;

        private Fixture() {
            this.service = new OrderProductValidationService(
                new StubProductPersistence(products),
                prices,
                new MapOptionGroupPersistence(groups),
                new MapOptionPersistence(options),
                new NoImagePersistence(),
                links,
                new NoExposureHourPersistence(),
                new ProductExposureCalculator(),
                new CupDepositPolicy()
            );
        }

        private List<OrderProductSnapshot> validate(List<OrderLineOptionSelection> selectedOptions) {
            return validate(selectedOptions, null, OrderMethod.DELIVERY);
        }

        private List<OrderProductSnapshot> validate(
            List<OrderLineOptionSelection> selectedOptions,
            Long priceId,
            OrderMethod orderMethod
        ) {
            return service.validate(
                List.of(OrderLineSelection.of(PRODUCT_ID, priceId, 1, selectedOptions)), orderMethod, NOW);
        }

        private void addPrice(
            Long id,
            String priceName,
            Integer deliveryPrice,
            Integer pickupPrice,
            Integer sort
        ) {
            prices.seed(ProductPrice.reconstitute(
                id, ProductId.of(PRODUCT_ID), priceName, deliveryPrice, null, pickupPrice, sort,
                null, null, null));
        }

        private void addProduct() {
            addProductWithoutPrice();
            addPrice(1L, null, 1000, null, 0);
        }

        private void addProductWithoutPrice() {
            addDiscountedProductWithoutPrice(1000, null);
        }

        private void addDiscountedProductWithoutPrice(Integer originalPrice, Integer discountPrice) {
            products.put(PRODUCT_ID, Product.reconstitute(
                PRODUCT_ID, ShopId.of(1L), null, "메뉴", null, originalPrice,
                ProductDiscountInfo.of(discountPrice, null), null, 0,
                false, null, false, null, true, 0,
                false, false, null, false, null, null, null, null, null, null
            ));
        }

        private void addGroup(Long id, boolean required, Integer minSelect, Integer maxSelect) {
            addGroup(id, required, minSelect, maxSelect, ProductOptionGroupType.NORMAL);
        }

        private void addGroup(
            Long id,
            boolean required,
            Integer minSelect,
            Integer maxSelect,
            ProductOptionGroupType groupType
        ) {
            groups.put(id, ProductOptionGroup.reconstitute(
                id, ProductId.of(PRODUCT_ID), "그룹" + id, null, required, false,
                minSelect, maxSelect, 0, true, groupType
            ));
            links.seed(PRODUCT_ID, id, groups.size() - 1);
        }

        private void addOption(Long id, Long groupId) {
            options.put(id, ProductOption.reconstitute(
                id, ProductOptionGroupId.of(groupId), "옵션" + id, 0, 0, false, null, true, null, null));
        }

        private void addDepositOption(Long id, Integer cupCount, Integer personalCupDiscount) {
            options.put(id, ProductOption.reconstitute(
                id, ProductOptionGroupId.of(DEPOSIT_GROUP), "옵션" + id, 0, 0, false, null, true,
                cupCount, personalCupDiscount));
        }
    }

    private static final class MapOptionGroupPersistence implements ProductOptionGroupLoadPort, ProductOptionGroupSavePort {

        private final Map<Long, ProductOptionGroup> groups;

        private MapOptionGroupPersistence(Map<Long, ProductOptionGroup> groups) {
            this.groups = groups;
        }

        @Override
        public ProductOptionGroup save(ProductOptionGroup group) {
            groups.put(group.getId(), group);
            return group;
        }

        @Override
        public Optional<ProductOptionGroup> findById(ProductOptionGroupId id) {
            return Optional.ofNullable(groups.get(id.value()));
        }

        @Override
        public List<ProductOptionGroup> findAllByIdIn(List<ProductOptionGroupId> ids) {
            return ids.stream()
                .map(id -> groups.get(id.value()))
                .filter(java.util.Objects::nonNull)
                .toList();
        }

        @Override
        public Optional<ProductOptionGroup> findByIdForUpdate(ProductOptionGroupId id) {
            return findById(id);
        }

        @Override
        public List<ProductOptionGroup> findAllByIdInForUpdate(List<ProductOptionGroupId> ids) {
            return findAllByIdIn(ids);
        }
    }

    private static final class MapOptionPersistence implements ProductOptionLoadPort, ProductOptionSavePort {

        private final Map<Long, ProductOption> options;

        private MapOptionPersistence(Map<Long, ProductOption> options) {
            this.options = options;
        }

        @Override
        public ProductOption save(ProductOption option) {
            options.put(option.getId(), option);
            return option;
        }

        @Override
        public Optional<ProductOption> findById(ProductOptionId id) {
            return Optional.ofNullable(options.get(id.value()));
        }

        @Override
        public List<ProductOption> findAllByOptionGroupId(ProductOptionGroupId optionGroupId) {
            return options.values().stream()
                .filter(option -> option.getOptionGroupId().equals(optionGroupId))
                .toList();
        }

        @Override
        public List<ProductOption> findAllByIdInForUpdate(List<ProductOptionId> ids) {
            return ids.stream()
                .map(id -> options.get(id.value()))
                .filter(java.util.Objects::nonNull)
                .toList();
        }

        @Override
        public List<ProductOption> findAllSoldOutExpiredBefore(LocalDateTime baseTime) {
            return List.of();
        }

        @Override
        public Optional<ProductOption> findByIdForUpdate(ProductOptionId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProductOption> findAllByOptionGroupIdForUpdate(ProductOptionGroupId optionGroupId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class NoImagePersistence implements ProductImageLoadPort, ProductImageSavePort {

        @Override
        public UploadedFileId findRepresentativeImageFileId(ProductId productId) {
            return null;
        }

        @Override
        public ProductImage save(ProductImage productImage) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ProductImage> findById(Long id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProductImage> findAllByProductId(ProductId productId) {
            return List.of();
        }

        @Override
        public void delete(ProductImage productImage) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class NoExposureHourPersistence implements ProductExposureHourLoadPort, ProductExposureHourSavePort {

        @Override
        public List<ProductExposureHour> saveAll(List<ProductExposureHour> hours) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProductExposureHour> findAllByProductId(ProductId productId) {
            return List.of();
        }

        @Override
        public void deleteAllByProductId(ProductId productId) {
            throw new UnsupportedOperationException();
        }
    }

    private static final class MapProductPricePersistence implements ProductPriceLoadPort, ProductPriceSavePort {

        private final Map<Long, ProductPrice> prices = new LinkedHashMap<>();

        private void seed(ProductPrice price) {
            prices.put(price.getId(), price);
        }

        @Override
        public ProductPrice save(ProductPrice productPrice) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ProductPrice> findById(ProductPriceId id) {
            return Optional.ofNullable(prices.get(id.value()));
        }

        @Override
        public List<ProductPrice> findAllByProductId(ProductId productId) {
            return prices.values().stream()
                .filter(price -> price.getProductId().equals(productId))
                .sorted(Comparator.comparingInt(ProductPrice::getSort))
                .toList();
        }

        @Override
        public List<ProductPrice> findAllOfActiveProductsByShopId(ShopId shopId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void deleteAllByIdIn(List<ProductPriceId> ids) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<ProductPrice> findByIdForUpdate(ProductPriceId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProductPrice> findAllByProductIdForUpdate(ProductId productId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<ProductPrice> findAllOfActiveProductsByShopIdForUpdate(ShopId shopId) {
            throw new UnsupportedOperationException();
        }
    }
}
