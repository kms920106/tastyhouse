package com.tastyhouse.application.architecture;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.core.domain.JavaAccess.Predicates.target;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static org.assertj.core.api.Assertions.assertThat;

class DerivedColumnWriterRulesTest {

    private static final String PRODUCT = "com.tastyhouse.domain.product.model.Product";
    private static final String PRODUCT_SERVICE_PACKAGE = "com.tastyhouse.application.product.service.";

    private static final String SHOP_RATING_SAVE_PORT =
        "com.tastyhouse.application.shop.port.out.write.ShopRatingSavePort";

    private static final Map<String, Set<String>> WRITERS = Map.of(
        PRODUCT + ".updateReviewStats(java.lang.Double, java.lang.Integer)",
        Set.of(PRODUCT_SERVICE_PACKAGE + "ProductReviewStatsService"),
        PRODUCT + ".syncOriginalPrice(java.lang.Integer)",
        Set.of(PRODUCT_SERVICE_PACKAGE + "ProductBasePriceService"),
        PRODUCT + ".syncPrices(java.lang.Integer, java.lang.Integer, java.math.BigDecimal)",
        Set.of(PRODUCT_SERVICE_PACKAGE + "ProductBasePriceService"),
        SHOP_RATING_SAVE_PORT + ".syncRating(com.tastyhouse.domain.shop.vo.ShopId)",
        Set.of("com.tastyhouse.application.shop.listener.ShopReviewRatingEventListener"),
        SHOP_RATING_SAVE_PORT + ".syncAllRatings()",
        Set.of("com.tastyhouse.application.shoprating.service.ShopRatingRecalculationSchedulerService"),
        "com.tastyhouse.domain.shop.model.Shop.changePhoneNumber(java.lang.String)",
        Set.of("com.tastyhouse.application.shop.service.ShopPhoneNumberService")
    );

    private final JavaClasses classes = new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("com.tastyhouse.application", "com.tastyhouse.domain");

    @Test
    void derivedColumnWritersShouldBeSealed() {
        WRITERS.forEach((sealedMethod, allowedCallers) -> noClasses()
            .that(areNotIn(allowedCallers, ownerOf(sealedMethod)))
            .should().accessTargetWhere(target(isMethod(sealedMethod)))
            .because("backend/docs/conventions/persistence.md의 파생 캐시 컬럼 단일 writer 규칙")
            .check(classes));
    }

    @Test
    void sealedDerivedColumnWritersShouldExist() {
        WRITERS.forEach((sealedMethod, allowedCallers) -> {
            Set<String> callers = classes.stream()
                .filter(javaClass -> javaClass.getAccessesFromSelf().stream()
                    .anyMatch(access -> isMethod(sealedMethod).test(access.getTarget())))
                .map(JavaClass::getFullName)
                .collect(Collectors.toSet());

            assertThat(classes.get(ownerOf(sealedMethod)).getMethods())
                .as("봉인 메서드의 시그니처가 바뀌었다. WRITERS를 함께 고친다")
                .anyMatch(method -> method.getFullName().equals(sealedMethod));
            assertThat(callers)
                .as(sealedMethod + "의 허용 호출 클래스가 더는 호출하지 않는다")
                .containsAll(allowedCallers);
        });
    }

    private static DescribedPredicate<JavaClass> areNotIn(Set<String> allowedCallers, String owner) {
        return DescribedPredicate.describe(
            "are not " + allowedCallers,
            javaClass -> !allowedCallers.contains(javaClass.getFullName()) && !javaClass.getFullName().equals(owner)
        );
    }

    private static DescribedPredicate<AccessTarget> isMethod(String fullName) {
        return DescribedPredicate.describe(fullName, accessTarget -> accessTarget.getFullName().equals(fullName));
    }

    private static String ownerOf(String methodFullName) {
        String qualifiedName = methodFullName.substring(0, methodFullName.indexOf('('));
        return qualifiedName.substring(0, qualifiedName.lastIndexOf('.'));
    }
}
