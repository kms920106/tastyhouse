package com.tastyhouse.application.architecture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RequiredLookupTranslationConventionTest {

    private static final List<Path> MODULE_SOURCE_ROOTS = List.of(
        Path.of("src/main/java"),
        Path.of("../web-application/src/main/java"),
        Path.of("../admin-application/src/main/java"),
        Path.of("../ceo-application/src/main/java"),
        Path.of("../batch-application/src/main/java"));

    private static final String NOT_FOUND_EXCEPTION = "ResourceNotFoundException";

    private static final Pattern LOAD_PORT_FIELD = Pattern.compile("private\\s+final\\s+(\\w+LoadPort)\\s+(\\w+)\\s*;");
    private static final Pattern TRANSLATION = Pattern.compile(
        "\\s*\\.\\s*orElseThrow\\s*\\(\\s*\\(\\s*\\)\\s*->\\s*new\\s+(ResourceNotFoundException|ApplicationException)"
            + "\\s*\\(\\s*(\\w+\\.\\w+)");

    private static final Map<String, String> TRANSLATIONS = Map.ofEntries(
        Map.entry("BannerLoadPort#findActiveById", "AdminErrorCode.BANNER_NOT_FOUND"),
        Map.entry("BugReportLoadPort#findByIdForUpdate", "AdminErrorCode.BUG_REPORT_NOT_FOUND"),
        Map.entry("CeoReplyPhraseLoadPort#findById", "CeoErrorCode.CEO_REPLY_PHRASE_NOT_FOUND"),
        Map.entry("CouponLoadPort#findActiveById", "ApplicationErrorCode.COUPON_NOT_FOUND"),
        Map.entry("CouponLoadPort#findActiveByIdForUpdate", "ApplicationErrorCode.COUPON_NOT_FOUND"),
        Map.entry("CouponLoadPort#findByIdIncludingDeleted", "ApplicationErrorCode.COUPON_INFO_NOT_FOUND"),
        Map.entry("EventAnnouncementLoadPort#findByEventId", "AdminErrorCode.EVENT_ANNOUNCEMENT_NOT_FOUND"),
        Map.entry("EventLoadPort#findActiveById", "ApplicationErrorCode.EVENT_NOT_FOUND"),
        Map.entry("EventWinnerLoadPort#findActiveById", "AdminErrorCode.EVENT_WINNER_NOT_FOUND"),
        Map.entry("FaqCategoryLoadPort#findActiveById", "AdminErrorCode.FAQ_CATEGORY_NOT_FOUND"),
        Map.entry("FaqLoadPort#findActiveById", "AdminErrorCode.FAQ_NOT_FOUND"),
        Map.entry("MemberCouponLoadPort#findByIdForUpdate", "ApplicationErrorCode.MEMBER_COUPON_NOT_FOUND"),
        Map.entry("MemberDeliveryAddressLoadPort#findById", "WebErrorCode.MEMBER_DELIVERY_ADDRESS_NOT_FOUND"),
        Map.entry("MemberLoadPort#findById", "ApplicationErrorCode.MEMBER_NOT_FOUND"),
        Map.entry("MemberLoadPort#findByIdForUpdate", "ApplicationErrorCode.MEMBER_NOT_FOUND"),
        Map.entry("MemberReferralLoadPort#findById", "ApplicationErrorCode.REFERRAL_NOT_FOUND"),
        Map.entry("MemberReferralLoadPort#findByIdForUpdate", "ApplicationErrorCode.REFERRAL_NOT_FOUND"),
        Map.entry("NoticeLoadPort#findActiveById", "AdminErrorCode.NOTICE_NOT_FOUND"),
        Map.entry("NotificationLoadPort#findById", "ApplicationErrorCode.NOTIFICATION_NOT_FOUND"),
        Map.entry("OrderLoadPort#findByIdIncludingDeleted", "ApplicationErrorCode.ORDER_NOT_FOUND"),
        Map.entry("OrderLoadPort#findByIdIncludingDeletedForUpdate", "ApplicationErrorCode.ORDER_NOT_FOUND"),
        Map.entry("PartnershipLoadPort#findActiveById", "AdminErrorCode.PARTNERSHIP_REQUEST_NOT_FOUND"),
        Map.entry("PaymentLoadPort#findById", "ApplicationErrorCode.PAYMENT_NOT_FOUND"),
        Map.entry("PaymentLoadPort#findByIdForUpdate", "ApplicationErrorCode.PAYMENT_NOT_FOUND"),
        Map.entry("PaymentLoadPort#findByPgOrderId", "ApplicationErrorCode.PAYMENT_NOT_FOUND"),
        Map.entry("PaymentLoadPort#findByPgOrderIdForUpdate", "ApplicationErrorCode.PAYMENT_NOT_FOUND"),
        Map.entry("PointLoadPort#findByMemberIdForUpdate", "ApplicationErrorCode.POINT_NOT_FOUND"),
        Map.entry("PolicyDocumentLoadPort#findByIdForUpdate", "AdminErrorCode.POLICY_NOT_FOUND"),
        Map.entry("PolicyDocumentLoadPort#findTypeById", "AdminErrorCode.POLICY_NOT_FOUND"),
        Map.entry("ProductBbqLoadPort#findByProductId", "ApplicationErrorCode.PRODUCT_NOT_FOUND"),
        Map.entry("ProductCategoryLoadPort#findById", "CeoErrorCode.PRODUCT_CATEGORY_NOT_FOUND"),
        Map.entry("ProductImageChangeRequestLoadPort#findByIdForUpdate", "ApplicationErrorCode.PRODUCT_IMAGE_CHANGE_REQUEST_NOT_FOUND"),
        Map.entry("ProductImageLoadPort#findById", "ApplicationErrorCode.PRODUCT_IMAGE_NOT_FOUND"),
        Map.entry("ProductLoadPort#findActiveById", "ApplicationErrorCode.PRODUCT_NOT_FOUND"),
        Map.entry("ProductLoadPort#findActiveByIdForUpdate", "ApplicationErrorCode.PRODUCT_NOT_FOUND"),
        Map.entry("ProductLoadPort#findByIdIncludingDeleted", "ApplicationErrorCode.PRODUCT_NOT_FOUND"),
        Map.entry("ProductLoadPort#findShopIdById", "ApplicationErrorCode.PRODUCT_NOT_FOUND"),
        Map.entry("ProductNutritionLoadPort#findByProductId", "CeoErrorCode.PRODUCT_NUTRITION_NOT_FOUND"),
        Map.entry("ProductOptionGroupLinkLoadPort#findByProductIdAndOptionGroupId", "ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND"),
        Map.entry("ProductOptionGroupLoadPort#findById", "ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND"),
        Map.entry("ProductOptionGroupLoadPort#findByIdForUpdate", "ApplicationErrorCode.PRODUCT_OPTION_GROUP_NOT_FOUND"),
        Map.entry("ProductOptionLoadPort#findByIdForUpdate", "CeoErrorCode.PRODUCT_OPTION_NOT_FOUND"),
        Map.entry("ProductPriceLoadPort#findById", "ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND"),
        Map.entry("ProductPriceLoadPort#findByIdForUpdate", "ApplicationErrorCode.PRODUCT_PRICE_NOT_FOUND"),
        Map.entry("ProductRepresentativeRequestLoadPort#findByIdForUpdate", "ApplicationErrorCode.PRODUCT_REPRESENTATIVE_REQUEST_NOT_FOUND"),
        Map.entry("ProductShopLinkLoadPort#findByProductIdAndShopId", "CeoErrorCode.PRODUCT_SHOP_LINK_NOT_FOUND"),
        Map.entry("ProductVegetarianRequestLoadPort#findByIdForUpdate", "ApplicationErrorCode.PRODUCT_VEGETARIAN_REQUEST_NOT_FOUND"),
        Map.entry("RankPeriodLoadPort#findActiveById", "AdminErrorCode.RANK_PERIOD_NOT_FOUND"),
        Map.entry("RankPrizeLoadPort#findActiveById", "AdminErrorCode.RANK_PRIZE_NOT_FOUND"),
        Map.entry("ReservationLoadPort#findByIdForUpdate", "ApplicationErrorCode.RESERVATION_NOT_FOUND"),
        Map.entry("ReviewBlindRequestLoadPort#findByIdForUpdate", "ApplicationErrorCode.REVIEW_BLIND_REQUEST_NOT_FOUND"),
        Map.entry("ReviewCommentLoadPort#findById", "ApplicationErrorCode.REVIEW_COMMENT_NOT_FOUND"),
        Map.entry("ReviewLoadPort#findById", "ApplicationErrorCode.REVIEW_NOT_FOUND"),
        Map.entry("ReviewLoadPort#findByIdForUpdate", "ApplicationErrorCode.REVIEW_NOT_FOUND"),
        Map.entry("ReviewOwnerReplyLoadPort#findByReviewId", "CeoErrorCode.REVIEW_OWNER_REPLY_NOT_FOUND"),
        Map.entry("ReviewReplyLoadPort#findById", "AdminErrorCode.REVIEW_REPLY_NOT_FOUND"),
        Map.entry("ShopAmenityLoadPort#findAmenityCategoryById", "ApplicationErrorCode.SHOP_AMENITY_CATEGORY_NOT_FOUND"),
        Map.entry("ShopBusinessHourLoadPort#findBreakTimeById", "ApplicationErrorCode.SHOP_BREAK_TIME_NOT_FOUND"),
        Map.entry("ShopBusinessHourLoadPort#findBusinessHourById", "ApplicationErrorCode.SHOP_BUSINESS_HOUR_NOT_FOUND"),
        Map.entry("ShopChoiceLoadPort#findById", "AdminErrorCode.SHOP_CHOICE_NOT_FOUND"),
        Map.entry("ShopContentBoardLoadPort#findById", "ApplicationErrorCode.SHOP_CONTENT_BOARD_NOT_FOUND"),
        Map.entry("ShopContentBoardLoadPort#findByIdForUpdate", "ApplicationErrorCode.SHOP_CONTENT_BOARD_NOT_FOUND"),
        Map.entry("ShopDeliveryAreaAdjustmentRequestLoadPort#findByIdForUpdate", "ApplicationErrorCode.SHOP_DELIVERY_AREA_ADJUSTMENT_REQUEST_NOT_FOUND"),
        Map.entry("ShopDeliveryAreaLoadPort#findById", "CeoErrorCode.SHOP_DELIVERY_AREA_NOT_FOUND"),
        Map.entry("ShopFoodTypeLoadPort#findFoodTypeCategoryById", "AdminErrorCode.SHOP_FOOD_TYPE_CATEGORY_NOT_FOUND"),
        Map.entry("ShopHygieneBadgeLoadPort#findById", "AdminErrorCode.SHOP_HYGIENE_BADGE_NOT_FOUND"),
        Map.entry("ShopImageChangeRequestLoadPort#findByIdForUpdate", "ApplicationErrorCode.SHOP_IMAGE_CHANGE_REQUEST_NOT_FOUND"),
        Map.entry("ShopLoadPort#findById", "ApplicationErrorCode.SHOP_NOT_FOUND"),
        Map.entry("ShopLoadPort#findByIdForUpdate", "ApplicationErrorCode.SHOP_NOT_FOUND"),
        Map.entry("ShopLoadPort#findVisibleById", "ApplicationErrorCode.SHOP_NOT_FOUND"),
        Map.entry("ShopMenuCollectionImageLoadPort#findByIdForUpdate", "ApplicationErrorCode.SHOP_MENU_COLLECTION_IMAGE_NOT_FOUND"),
        Map.entry("ShopNoticeLoadPort#findByIdForUpdate", "ApplicationErrorCode.SHOP_NOTICE_NOT_FOUND"),
        Map.entry("ShopOrderNoticeLoadPort#findByShopIdForUpdate", "ApplicationErrorCode.SHOP_ORDER_NOTICE_NOT_FOUND"),
        Map.entry("ShopPhoneNumberLoadPort#findShopIdById", "ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND"),
        Map.entry("ShopPhotoCategoryLoadPort#findPhotoCategoryById", "AdminErrorCode.SHOP_PHOTO_CATEGORY_NOT_FOUND"),
        Map.entry("ShopPhotoCategoryLoadPort#findPhotoCategoryImageById", "AdminErrorCode.SHOP_PHOTO_CATEGORY_IMAGE_NOT_FOUND"),
        Map.entry("ShopRequestIndexLoadPort#findById", "ApplicationErrorCode.SHOP_REQUEST_NOT_FOUND"),
        Map.entry("ShopRequestIndexLoadPort#findByRequestTypeAndSourceRequestId", "ApplicationErrorCode.SHOP_REQUEST_NOT_FOUND"),
        Map.entry("ShopRiderGuideLoadPort#findByShopId", "ApplicationErrorCode.SHOP_RIDER_VISIT_GUIDE_NOT_FOUND"),
        Map.entry("ShopRiderGuideLoadPort#findByShopIdForUpdate", "ApplicationErrorCode.SHOP_RIDER_VISIT_GUIDE_NOT_FOUND"),
        Map.entry("ShopSuspensionLoadPort#findById", "CeoErrorCode.SHOP_SUSPENSION_NOT_FOUND"),
        Map.entry("ShopTemporaryClosureLoadPort#findById", "CeoErrorCode.SHOP_TEMPORARY_CLOSURE_NOT_FOUND"),
        Map.entry("StorePriceVerificationLoadPort#findByIdForUpdate", "ApplicationErrorCode.SHOP_STORE_PRICE_VERIFICATION_NOT_FOUND")
    );

    private static final Set<String> USE_CASE_CODES = Set.of(
        "OrderProductLoadPort#findById=WebErrorCode.ORDER_PRODUCT_NOT_FOUND",
        "OrderProductLoadPort#findById=WebErrorCode.REVIEW_ORDER_PRODUCT_NOT_FOUND",
        "ProductLoadPort#findActiveById=WebErrorCode.ORDER_PRODUCT_NOT_FOUND",
        "ProductOptionGroupLoadPort#findById=WebErrorCode.ORDER_OPTION_GROUP_NOT_FOUND",
        "ProductOptionLoadPort#findById=WebErrorCode.ORDER_OPTION_NOT_FOUND",
        "ReviewBlindRequestLoadPort#findByIdForUpdate=ApplicationErrorCode.SHOP_REQUEST_NOT_FOUND",
        "ShopDeliveryAreaAdjustmentRequestLoadPort#findByIdForUpdate=ApplicationErrorCode.SHOP_REQUEST_NOT_FOUND",
        "ShopImageChangeRequestLoadPort#findByIdForUpdate=ApplicationErrorCode.SHOP_REQUEST_NOT_FOUND"
    );

    private final List<Translation> translations = scanTranslations();

    @Test
    void notFoundTranslationsShouldMatchTable() {
        List<String> violations = translations.stream()
            .filter(translation -> translation.exceptionType().equals(NOT_FOUND_EXCEPTION))
            .filter(translation -> !translation.code().equals(TRANSLATIONS.get(translation.key())))
            .filter(translation -> !USE_CASE_CODES.contains(translation.pair()))
            .map(Translation::toString)
            .sorted()
            .toList();

        assertThat(violations)
            .as("같은 포트 조회의 404는 같은 코드로 번역한다 — 표에 없으면 TRANSLATIONS 또는 USE_CASE_CODES에 행을 추가한다"
                + "(backend/docs/conventions/ports-cqrs.md의 필수 조회 규칙)")
            .isEmpty();
    }

    @Test
    void aggregateNotFoundShouldUseResourceNotFoundException() {
        List<String> violations = translations.stream()
            .filter(translation -> translation.code().equals(TRANSLATIONS.get(translation.key())))
            .filter(translation -> !translation.exceptionType().equals(NOT_FOUND_EXCEPTION))
            .map(Translation::toString)
            .sorted()
            .toList();

        assertThat(violations)
            .as("애그리거트 고유의 없음은 ApplicationException이 아니라 ResourceNotFoundException으로 던진다"
                + "(backend/docs/conventions/ports-cqrs.md의 필수 조회 규칙)")
            .isEmpty();
    }

    @Test
    void tableEntriesShouldBeUsed() {
        Set<String> unused = TRANSLATIONS.entrySet().stream()
            .map(entry -> entry.getKey() + "=" + entry.getValue())
            .collect(Collectors.toCollection(TreeSet::new));
        unused.addAll(USE_CASE_CODES);
        translations.stream().map(Translation::pair).forEach(unused::remove);

        assertThat(unused)
            .as("TRANSLATIONS·USE_CASE_CODES에 쓰는 곳이 없는 행이 남았다 — 행을 지운다")
            .isEmpty();
    }

    @Test
    void scanFindsTranslations() {
        assertThat(translations)
            .as("번역을 하나도 찾지 못하면 경로나 추출 규칙이 틀려 이 규칙이 공허하게 통과한다")
            .isNotEmpty();
    }

    private static List<Translation> scanTranslations() {
        return MODULE_SOURCE_ROOTS.stream()
            .flatMap(root -> javaSourcesUnder(root).stream())
            .flatMap(path -> translationsIn(path).stream())
            .toList();
    }

    private static List<Path> javaSourcesUnder(Path root) {
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(path -> path.toString().endsWith(".java")).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("소스 스캔에 실패했다: " + root, e);
        }
    }

    private static List<Translation> translationsIn(Path path) {
        String source = read(path);
        List<Translation> found = new ArrayList<>();
        Matcher field = LOAD_PORT_FIELD.matcher(source);
        while (field.find()) {
            Matcher call = Pattern.compile("\\b" + field.group(2) + "\\s*\\.\\s*(find\\w*)\\s*\\(").matcher(source);
            while (call.find()) {
                Matcher translation = TRANSLATION.matcher(source);
                translation.region(endOfArguments(source, call.end()), source.length());
                if (translation.lookingAt()) {
                    found.add(new Translation(
                        field.group(1) + "#" + call.group(1),
                        translation.group(2),
                        translation.group(1),
                        path.getFileName().toString()
                    ));
                }
            }
        }
        return found;
    }

    private static int endOfArguments(String source, int start) {
        int depth = 1;
        boolean inString = false;
        for (int i = start; i < source.length(); i++) {
            char current = source.charAt(i);
            if (inString) {
                if (current == '\\') {
                    i++;
                } else if (current == '"') {
                    inString = false;
                }
            } else if (current == '"') {
                inString = true;
            } else if (current == '(') {
                depth++;
            } else if (current == ')' && --depth == 0) {
                return i + 1;
            }
        }
        throw new IllegalStateException("괄호 짝을 찾지 못했다: " + source.substring(start, Math.min(source.length(), start + 80)));
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new UncheckedIOException("소스를 읽지 못했다: " + path, e);
        }
    }

    private record Translation(String key, String code, String exceptionType, String file) {

        private String pair() {
            return key + "=" + code;
        }

        @Override
        public String toString() {
            return file + ": " + pair() + " (" + exceptionType + ")";
        }
    }
}
