package com.tastyhouse.application.shared.port.out;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.tastyhouse.application.banner.port.out.write.BannerLoadPort;
import com.tastyhouse.application.bug.port.out.write.BugReportLoadPort;
import com.tastyhouse.application.ceo.port.out.write.CeoReplyPhraseLoadPort;
import com.tastyhouse.application.event.port.out.write.EventAnnouncementLoadPort;
import com.tastyhouse.application.event.port.out.write.EventLoadPort;
import com.tastyhouse.application.event.port.out.write.EventWinnerLoadPort;
import com.tastyhouse.application.faq.port.out.write.FaqCategoryLoadPort;
import com.tastyhouse.application.faq.port.out.write.FaqLoadPort;
import com.tastyhouse.application.notice.port.out.write.NoticeLoadPort;
import com.tastyhouse.application.notification.port.out.write.NotificationLoadPort;
import com.tastyhouse.application.partnership.port.out.write.PartnershipLoadPort;
import com.tastyhouse.application.policy.port.out.write.PolicyDocumentLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductBbqLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductCategoryLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductImageChangeRequestLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductImageLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductNutritionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupLinkLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionGroupLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductOptionLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductPriceLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductRepresentativeRequestLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductShopLinkLoadPort;
import com.tastyhouse.application.product.port.out.write.ProductVegetarianRequestLoadPort;
import com.tastyhouse.application.product.port.out.write.StorePriceVerificationLoadPort;
import com.tastyhouse.application.rank.port.out.write.RankPeriodLoadPort;
import com.tastyhouse.application.rank.port.out.write.RankPrizeLoadPort;
import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.application.shared.exception.ResourceNotFoundException;
import com.tastyhouse.application.shop.port.out.write.ShopAmenityLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopBusinessHourLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopChoiceLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopContentBoardLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryAreaAdjustmentRequestLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopDeliveryAreaLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopFoodTypeLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopHygieneBadgeLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopImageChangeRequestLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopMenuCollectionImageLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopNoticeLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopOrderNoticeLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopPhoneNumberLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopPhotoCategoryLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopRequestIndexLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopRiderGuideLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopSuspensionLoadPort;
import com.tastyhouse.application.shop.port.out.write.ShopTemporaryClosureLoadPort;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

class LoadPortRequiredLookupContractTest {

    private static final List<Row> ROWS = List.of(
        new Row(BannerLoadPort.class, "loadActiveById", ApplicationErrorCode.BANNER_NOT_FOUND),
        new Row(BugReportLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.BUG_REPORT_NOT_FOUND),
        new Row(CeoReplyPhraseLoadPort.class, "loadById", ApplicationErrorCode.CEO_REPLY_PHRASE_NOT_FOUND),
        new Row(EventAnnouncementLoadPort.class, "loadByEventId", ApplicationErrorCode.EVENT_ANNOUNCEMENT_NOT_FOUND),
        new Row(EventLoadPort.class, "loadActiveById", ApplicationErrorCode.EVENT_NOT_FOUND),
        new Row(EventWinnerLoadPort.class, "loadActiveById", ApplicationErrorCode.EVENT_WINNER_NOT_FOUND),
        new Row(FaqCategoryLoadPort.class, "loadActiveById", ApplicationErrorCode.FAQ_CATEGORY_NOT_FOUND),
        new Row(FaqLoadPort.class, "loadActiveById", ApplicationErrorCode.FAQ_NOT_FOUND),
        new Row(NoticeLoadPort.class, "loadActiveById", ApplicationErrorCode.NOTICE_NOT_FOUND),
        new Row(NotificationLoadPort.class, "loadById", ApplicationErrorCode.NOTIFICATION_NOT_FOUND),
        new Row(PartnershipLoadPort.class, "loadActiveById", ApplicationErrorCode.PARTNERSHIP_REQUEST_NOT_FOUND),
        new Row(PolicyDocumentLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.POLICY_NOT_FOUND),
        new Row(PolicyDocumentLoadPort.class, "loadTypeById", ApplicationErrorCode.POLICY_NOT_FOUND),
        new Row(ProductBbqLoadPort.class, "loadByProductId", ApplicationErrorCode.PRODUCT_NOT_FOUND),
        new Row(ProductCategoryLoadPort.class, "loadById", ApplicationErrorCode.PRODUCT_CATEGORY_NOT_FOUND),
        new Row(ProductImageChangeRequestLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.PRODUCT_IMAGE_CHANGE_REQUEST_NOT_FOUND),
        new Row(ProductImageLoadPort.class, "loadById", ApplicationErrorCode.PRODUCT_IMAGE_NOT_FOUND),
        new Row(ProductLoadPort.class, "loadActiveById", ApplicationErrorCode.PRODUCT_NOT_FOUND),
        new Row(ProductLoadPort.class, "loadActiveByIdForUpdate", ApplicationErrorCode.PRODUCT_NOT_FOUND),
        new Row(ProductLoadPort.class, "loadByIdIncludingDeleted", ApplicationErrorCode.PRODUCT_NOT_FOUND),
        new Row(ProductNutritionLoadPort.class, "loadByProductId", ApplicationErrorCode.PRODUCT_NUTRITION_NOT_FOUND),
        new Row(ProductOptionGroupLinkLoadPort.class, "loadByProductIdAndOptionGroupId", ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND),
        new Row(ProductOptionGroupLoadPort.class, "loadById", ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND),
        new Row(ProductOptionGroupLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND),
        new Row(ProductOptionLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.PRODUCT_OPTION_NOT_FOUND),
        new Row(ProductPriceLoadPort.class, "loadById", ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND),
        new Row(ProductPriceLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND),
        new Row(ProductRepresentativeRequestLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.PRODUCT_REPRESENTATIVE_REQUEST_NOT_FOUND),
        new Row(ProductShopLinkLoadPort.class, "loadByProductIdAndShopId", ApplicationErrorCode.PRODUCT_SHOP_LINK_NOT_FOUND),
        new Row(ProductVegetarianRequestLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.PRODUCT_VEGETARIAN_REQUEST_NOT_FOUND),
        new Row(RankPeriodLoadPort.class, "loadActiveById", ApplicationErrorCode.RANK_PERIOD_NOT_FOUND),
        new Row(RankPrizeLoadPort.class, "loadActiveById", ApplicationErrorCode.RANK_PRIZE_NOT_FOUND),
        new Row(ShopAmenityLoadPort.class, "loadAmenityCategoryById", ApplicationErrorCode.SHOP_AMENITY_CATEGORY_NOT_FOUND),
        new Row(ShopBusinessHourLoadPort.class, "loadBreakTimeById", ApplicationErrorCode.SHOP_BREAK_TIME_NOT_FOUND),
        new Row(ShopBusinessHourLoadPort.class, "loadBusinessHourById", ApplicationErrorCode.SHOP_BUSINESS_HOUR_NOT_FOUND),
        new Row(ShopChoiceLoadPort.class, "loadById", ApplicationErrorCode.SHOP_CHOICE_NOT_FOUND),
        new Row(ShopContentBoardLoadPort.class, "loadById", ApplicationErrorCode.SHOP_CONTENT_BOARD_NOT_FOUND),
        new Row(ShopContentBoardLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.SHOP_CONTENT_BOARD_NOT_FOUND),
        new Row(ShopDeliveryAreaAdjustmentRequestLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST_NOT_FOUND),
        new Row(ShopDeliveryAreaLoadPort.class, "loadById", ApplicationErrorCode.SHOP_DELIVERY_AREA_NOT_FOUND),
        new Row(ShopFoodTypeLoadPort.class, "loadFoodTypeCategoryById", ApplicationErrorCode.SHOP_FOOD_TYPE_CATEGORY_NOT_FOUND),
        new Row(ShopHygieneBadgeLoadPort.class, "loadById", ApplicationErrorCode.SHOP_HYGIENE_BADGE_NOT_FOUND),
        new Row(ShopImageChangeRequestLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.SHOP_IMAGE_CHANGE_REQUEST_NOT_FOUND),
        new Row(ShopLoadPort.class, "loadById", ApplicationErrorCode.SHOP_NOT_FOUND),
        new Row(ShopLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.SHOP_NOT_FOUND),
        new Row(ShopLoadPort.class, "loadVisibleById", ApplicationErrorCode.SHOP_NOT_FOUND),
        new Row(ShopMenuCollectionImageLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND),
        new Row(ShopNoticeLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.SHOP_NOTICE_NOT_FOUND),
        new Row(ShopOrderNoticeLoadPort.class, "loadByShopIdForUpdate", ApplicationErrorCode.SHOP_ORDER_NOTICE_NOT_FOUND),
        new Row(ShopPhoneNumberLoadPort.class, "loadShopIdById", ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND),
        new Row(ShopPhotoCategoryLoadPort.class, "loadPhotoCategoryById", ApplicationErrorCode.SHOP_PHOTO_CATEGORY_NOT_FOUND),
        new Row(ShopPhotoCategoryLoadPort.class, "loadPhotoCategoryImageById", ApplicationErrorCode.SHOP_PHOTO_CATEGORY_IMAGE_NOT_FOUND),
        new Row(ShopRequestIndexLoadPort.class, "loadById", ApplicationErrorCode.SHOP_REQUEST_NOT_FOUND),
        new Row(ShopRequestIndexLoadPort.class, "loadByRequestTypeAndSourceRequestId", ApplicationErrorCode.SHOP_REQUEST_NOT_FOUND),
        new Row(ShopRiderGuideLoadPort.class, "loadByShopId", ApplicationErrorCode.SHOP_RIDER_VISIT_GUIDE_NOT_FOUND),
        new Row(ShopRiderGuideLoadPort.class, "loadByShopIdForUpdate", ApplicationErrorCode.SHOP_RIDER_VISIT_GUIDE_NOT_FOUND),
        new Row(ShopSuspensionLoadPort.class, "loadById", ApplicationErrorCode.SHOP_SUSPENSION_NOT_FOUND),
        new Row(ShopTemporaryClosureLoadPort.class, "loadById", ApplicationErrorCode.SHOP_TEMPORARY_CLOSURE_NOT_FOUND),
        new Row(StorePriceVerificationLoadPort.class, "loadByIdForUpdate", ApplicationErrorCode.SHOP_STORE_PRICE_VERIFICATION_NOT_FOUND)
    );

    @Test
    void rowsShouldCoverEveryLoadMethod() {
        List<String> loadMethods = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.tastyhouse.application")
            .stream()
            .filter(JavaClass::isInterface)
            .filter(resideInAPackage("com.tastyhouse.application..port.out.write.."))
            .filter(port -> port.getSimpleName().endsWith("LoadPort"))
            .flatMap(port -> port.getMethods().stream())
            .filter(method -> method.getName().startsWith("load"))
            .map(method -> method.getOwner().getSimpleName() + "#" + method.getName())
            .toList();

        assertThat(ROWS.stream().map(Row::toString).toList())
            .as("LoadPort의 load…마다 번역 코드를 ROWS에 한 줄씩 적는다")
            .containsExactlyInAnyOrderElementsOf(loadMethods);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("rows")
    void loadShouldThrowNotFoundWhenFindIsEmpty(Row row) {
        Method load = Arrays.stream(row.port().getMethods())
            .filter(method -> method.getName().equals(row.loadMethod()))
            .findFirst()
            .orElseThrow();
        Object port = Proxy.newProxyInstance(row.port().getClassLoader(), new Class<?>[]{row.port()}, emptyFinder());

        Throwable thrown = catchThrowable(() -> load.invoke(port, new Object[load.getParameterCount()]));

        assertThat(thrown).isInstanceOf(InvocationTargetException.class);
        assertThat(thrown.getCause())
            .isInstanceOfSatisfying(
                ResourceNotFoundException.class,
                exception -> assertThat(exception.getErrorCode()).isEqualTo(row.code())
            );
    }

    private static Stream<Row> rows() {
        return ROWS.stream();
    }

    private static InvocationHandler emptyFinder() {
        return (proxy, method, args) -> {
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            if (method.getReturnType().equals(Optional.class)) {
                return Optional.empty();
            }
            throw new UnsupportedOperationException(method.toString());
        };
    }

    private record Row(Class<?> port, String loadMethod, ApplicationErrorCode code) {

        @Override
        public String toString() {
            return port.getSimpleName() + "#" + loadMethod;
        }
    }
}
