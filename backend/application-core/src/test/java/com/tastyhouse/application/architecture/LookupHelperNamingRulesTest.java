package com.tastyhouse.application.architecture;

import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static org.assertj.core.api.Assertions.assertThat;

class LookupHelperNamingRulesTest {

    private static final String LOCK_SUFFIX = "ForUpdate";
    private static final String FIND_PREFIX = "find";
    private static final String DOMAIN_PACKAGE = "com.tastyhouse.domain..";

    private static final Set<String> FOR_UPDATE_NOT_LAST_SEALED = Set.of(
        "com.tastyhouse.application.coupon.service.CouponDeleteService.findCouponForUpdateOrThrow(com.tastyhouse.domain.coupon.vo.CouponId)",
        "com.tastyhouse.application.coupon.service.CouponUpdateService.findCouponForUpdateOrThrow(com.tastyhouse.domain.coupon.vo.CouponId)"
    );

    private static final Set<String> FIND_RETURNING_DOMAIN_SEALED = Set.of(
        "com.tastyhouse.application.banner.service.BannerDeleteService.findBannerOrThrow(com.tastyhouse.domain.banner.vo.BannerId)",
        "com.tastyhouse.application.banner.service.BannerUpdateService.findBannerOrThrow(com.tastyhouse.domain.banner.vo.BannerId)",
        "com.tastyhouse.application.coupon.service.CouponDeleteService.findCouponForUpdateOrThrow(com.tastyhouse.domain.coupon.vo.CouponId)",
        "com.tastyhouse.application.coupon.service.CouponIssueService.findCouponOrThrow(com.tastyhouse.domain.coupon.vo.CouponId)",
        "com.tastyhouse.application.coupon.service.CouponUpdateService.findCouponForUpdateOrThrow(com.tastyhouse.domain.coupon.vo.CouponId)",
        "com.tastyhouse.application.event.service.EventDeleteService.findEventOrThrow(com.tastyhouse.domain.event.vo.EventId)",
        "com.tastyhouse.application.event.service.EventUpdateService.findEventOrThrow(com.tastyhouse.domain.event.vo.EventId)",
        "com.tastyhouse.application.faq.service.FaqCategoryDeleteService.findCategoryOrThrow(com.tastyhouse.domain.faq.vo.FaqCategoryId)",
        "com.tastyhouse.application.faq.service.FaqCategoryUpdateService.findCategoryOrThrow(com.tastyhouse.domain.faq.vo.FaqCategoryId)",
        "com.tastyhouse.application.faq.service.FaqDeleteService.findFaqOrThrow(com.tastyhouse.domain.faq.vo.FaqId)",
        "com.tastyhouse.application.faq.service.FaqUpdateService.findFaqOrThrow(com.tastyhouse.domain.faq.vo.FaqId)",
        "com.tastyhouse.application.notice.service.NoticeDeleteService.findNoticeOrThrow(com.tastyhouse.domain.notice.vo.NoticeId)",
        "com.tastyhouse.application.notice.service.NoticeUpdateService.findNoticeOrThrow(com.tastyhouse.domain.notice.vo.NoticeId)",
        "com.tastyhouse.application.partnership.service.PartnershipDeleteService.findPartnershipRequestOrThrow(com.tastyhouse.domain.partnership.vo.PartnershipRequestId)",
        "com.tastyhouse.application.partnership.service.PartnershipManagementStatusChangeService.findPartnershipRequestOrThrow(com.tastyhouse.domain.partnership.vo.PartnershipRequestId)",
        "com.tastyhouse.application.point.service.PointLedgerService.findPointOrThrow(com.tastyhouse.domain.member.vo.MemberId)",
        "com.tastyhouse.application.policy.service.PolicyUpdateService.findPolicyDocumentOrThrow(com.tastyhouse.domain.policy.vo.PolicyDocumentId)",
        "com.tastyhouse.application.rank.service.RankPeriodManagementReader.findPeriodOrThrow(com.tastyhouse.domain.rank.vo.RankPeriodId)",
        "com.tastyhouse.application.rank.service.RankPrizeManagementReader.findPrizeOrThrow(com.tastyhouse.domain.rank.vo.RankPrizeId)",
        "com.tastyhouse.application.shop.service.ShopDeliveryAreaAdjustmentService.findRequestForUpdate(java.lang.Long)",
        "com.tastyhouse.application.shop.service.ShopDeliveryTipViewQueryService.findVisibleShopAggregate(java.lang.Long)",
        "com.tastyhouse.application.shop.service.ShopPhoneNumberRegistryService.findInShop(java.util.List, java.lang.Long)",
        "com.tastyhouse.application.shop.service.ShopRiderGuideService.findActiveShop(java.lang.Long)",
        "com.tastyhouse.application.shop.service.ShopRiderGuideService.findOrCreateForUpdate(java.lang.Long)",
        "com.tastyhouse.application.shop.service.ShopRiderGuideService.findShop(java.lang.Long)"
    );

    private final JavaClasses classes = new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("com.tastyhouse.application");

    @Test
    void forUpdateShouldBeTheLastWord() {
        Set<String> violations = namesOf(LookupHelperNamingRulesTest::hasForUpdateBeforeLast);
        violations.removeAll(FOR_UPDATE_NOT_LAST_SEALED);

        assertThat(violations)
            .as("잠금 조회의 이름은 ForUpdate로 끝난다 — ContendedStateLockRulesTest가 이름 끝의 ForUpdate로 잠금을 인식한다"
                + "(backend/docs/conventions/ports-cqrs.md의 필수 조회 규칙)")
            .isEmpty();
    }

    @Test
    void findShouldNotReturnRequiredDomainObject() {
        Set<String> violations = namesOf(LookupHelperNamingRulesTest::isFindHelperReturningDomain);
        violations.removeAll(FIND_RETURNING_DOMAIN_SEALED);

        assertThat(violations)
            .as("find…는 없을 수 있는 조회(Optional)다 — 반드시 있어야 하는 조회는 포트의 load…를 부르고, "
                + "다른 로직이 있는 헬퍼는 load…로 이름 짓는다(backend/docs/conventions/ports-cqrs.md의 필수 조회 규칙)")
            .isEmpty();
    }

    @Test
    void sealedEntriesShouldNotBeStale() {
        Set<String> staleForUpdate = new TreeSet<>(FOR_UPDATE_NOT_LAST_SEALED);
        staleForUpdate.removeAll(namesOf(LookupHelperNamingRulesTest::hasForUpdateBeforeLast));
        Set<String> staleFind = new TreeSet<>(FIND_RETURNING_DOMAIN_SEALED);
        staleFind.removeAll(namesOf(LookupHelperNamingRulesTest::isFindHelperReturningDomain));

        assertThat(staleForUpdate).as("FOR_UPDATE_NOT_LAST_SEALED에 없어졌거나 고쳐진 항목이 남았다").isEmpty();
        assertThat(staleFind).as("FIND_RETURNING_DOMAIN_SEALED에 없어졌거나 고쳐진 항목이 남았다").isEmpty();
    }

    @Test
    void checkedMethodsExist() {
        assertThat(namesOf(method -> method.getName().endsWith(LOCK_SUFFIX)))
            .as("ForUpdate로 끝나는 메서드가 0건이면 규칙이 공허하게 통과한다")
            .isNotEmpty();
    }

    private Set<String> namesOf(Predicate<JavaMethod> predicate) {
        return classes.stream()
            .flatMap(javaClass -> javaClass.getMethods().stream())
            .filter(method -> !method.getModifiers().contains(JavaModifier.SYNTHETIC))
            .filter(method -> !method.getModifiers().contains(JavaModifier.BRIDGE))
            .filter(predicate)
            .map(JavaMethod::getFullName)
            .collect(Collectors.toCollection(TreeSet::new));
    }

    private static boolean hasForUpdateBeforeLast(JavaMethod method) {
        return method.getName().contains(LOCK_SUFFIX) && !method.getName().endsWith(LOCK_SUFFIX);
    }

    private static boolean isFindHelperReturningDomain(JavaMethod method) {
        return !method.getOwner().isInterface()
            && !method.getModifiers().contains(JavaModifier.PUBLIC)
            && method.getName().startsWith(FIND_PREFIX)
            && resideInAPackage(DOMAIN_PACKAGE).test(method.getRawReturnType());
    }
}
