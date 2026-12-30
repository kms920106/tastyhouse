package com.tastyhouse.application.architecture;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaFieldAccess;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import com.tastyhouse.application.shared.exception.ApplicationErrorCode;
import com.tastyhouse.architecture.ModuleOrigin;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static org.assertj.core.api.Assertions.assertThat;

class MovedErrorCodeOwnershipRulesTest {

    private static final String WRITE_PORT_PACKAGE = "com.tastyhouse.application..port.out.write..";

    private static final Map<ApplicationErrorCode, String> MOVED_APP_CODES = Map.ofEntries(
        Map.entry(ApplicationErrorCode.BANNER_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.BUG_REPORT_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.CEO_REPLY_PHRASE_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.EVENT_ANNOUNCEMENT_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.EVENT_WINNER_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.FAQ_CATEGORY_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.FAQ_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.NOTICE_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.PARTNERSHIP_REQUEST_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.POLICY_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.PRODUCT_CATEGORY_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.PRODUCT_NUTRITION_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.PRODUCT_OPTION_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.PRODUCT_SHOP_LINK_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.RANK_PERIOD_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.RANK_PRIZE_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.SHOP_CHOICE_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.SHOP_DELIVERY_AREA_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.SHOP_FOOD_TYPE_CATEGORY_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.SHOP_HYGIENE_BADGE_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.SHOP_PHONE_NUMBER_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.SHOP_PHOTO_CATEGORY_IMAGE_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.SHOP_PHOTO_CATEGORY_NOT_FOUND, ModuleOrigin.ADMIN),
        Map.entry(ApplicationErrorCode.SHOP_SUSPENSION_NOT_FOUND, ModuleOrigin.CEO),
        Map.entry(ApplicationErrorCode.SHOP_TEMPORARY_CLOSURE_NOT_FOUND, ModuleOrigin.CEO)
    );

    private final JavaClasses classes = new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("com.tastyhouse.application");

    @Test
    void movedCodesShouldOnlyBeUsedByPortDefaultsOrOriginApp() {
        List<String> violations = new ArrayList<>();
        for (JavaFieldAccess access : movedCodeAccesses()) {
            JavaClass accessor = access.getOriginOwner();
            if (accessor.isEquivalentTo(ApplicationErrorCode.class) || isWritePort(accessor)) {
                continue;
            }
            String originApp = MOVED_APP_CODES.get(ApplicationErrorCode.valueOf(access.getName()));
            if (!ModuleOrigin.isFrom(accessor, originApp)) {
                violations.add(access.getDescription() + " : " + originApp + " 전용 코드다");
            }
        }

        assertThat(violations)
            .as("앱 카탈로그에서 core로 옮긴 에러코드는 LoadPort의 default load…와 원래 앱 모듈만 쓴다"
                + "(backend/docs/conventions/errors.md의 예외·에러코드 소유 규칙)")
            .isEmpty();
    }

    @Test
    void movedCodesShouldBeReferenced() {
        Set<String> unreferenced = MOVED_APP_CODES.keySet().stream()
            .map(Enum::name)
            .collect(Collectors.toCollection(TreeSet::new));
        movedCodeAccesses().stream()
            .filter(access -> isWritePort(access.getOriginOwner()))
            .map(JavaFieldAccess::getName)
            .forEach(unreferenced::remove);

        assertThat(unreferenced)
            .as("옮겼다고 적은 코드를 쓰는 포트 default가 없다 — 이관이 빠졌거나 표에 잘못 적었다")
            .isEmpty();
    }

    private List<JavaFieldAccess> movedCodeAccesses() {
        Set<String> movedNames = MOVED_APP_CODES.keySet().stream().map(Enum::name).collect(Collectors.toSet());
        return classes.stream()
            .flatMap(javaClass -> javaClass.getFieldAccessesFromSelf().stream())
            .filter(access -> access.getTargetOwner().isEquivalentTo(ApplicationErrorCode.class))
            .filter(access -> movedNames.contains(access.getName()))
            .toList();
    }

    private static boolean isWritePort(JavaClass javaClass) {
        return resideInAPackage(WRITE_PORT_PACKAGE).test(javaClass);
    }
}
