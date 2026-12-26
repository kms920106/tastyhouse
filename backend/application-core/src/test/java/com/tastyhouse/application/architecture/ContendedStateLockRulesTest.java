package com.tastyhouse.application.architecture;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContendedStateLockRulesTest {

    private static final String LOCK_SUFFIX = "ForUpdate";
    private static final String LOAD_PORT_SUFFIX = "LoadPort";
    private static final String SAVE_PORT_SUFFIX = "SavePort";
    private static final String WRITE_PORT_PACKAGE_SEGMENT = ".port.out.write";
    private static final String DOMAIN_PACKAGE = "com.tastyhouse.domain";
    private static final Set<String> SAVE_METHOD_NAMES = Set.of("save", "saveImmediately");
    private static final int MIN_CONTENDED_SAVE_METHODS = 109;

    private static final Set<String> CONTENDED_AGGREGATES = Set.of(
        "MemberCoupon",
        "Point",
        "Payment",
        "PaymentBenefitSettlement",
        "Order",
        "Reservation",
        "Member",
        "MemberReferral",
        "SmsVerification",
        "MailVerification",
        "Product",
        "ProductOption",
        "ProductCommonOption",
        "ProductPrice",
        "Shop",
        "Review",
        "ReviewBlindRequest",
        "ShopImageChangeRequest",
        "ShopDeliveryAreaAdjustmentRequest",
        "ShopMenuCollectionImage",
        "ProductImageChangeRequest",
        "ProductVegetarianRequest",
        "ProductRepresentativeRequest",
        "StorePriceVerification"
    );

    private static final Set<String> INSERT_ONLY = Set.of(
        "com.tastyhouse.application.coupon.service.CouponIssueService.issueCoupon(com.tastyhouse.domain.member.vo.MemberId, com.tastyhouse.domain.coupon.vo.CouponId)",
        "com.tastyhouse.application.payment.service.PaymentConfirmationService.open(com.tastyhouse.domain.member.vo.MemberId, com.tastyhouse.domain.order.vo.OrderId, com.tastyhouse.domain.payment.model.PaymentMethod)",
        "com.tastyhouse.application.payment.service.PaymentBenefitSettlementService.register(com.tastyhouse.domain.payment.model.PaymentBenefitSettlement)",
        "com.tastyhouse.application.order.service.OrderPlacementService.place(com.tastyhouse.domain.member.vo.MemberId, com.tastyhouse.domain.order.model.OrderPlacement)",
        "com.tastyhouse.application.reservation.service.ReservationBookingService.book(com.tastyhouse.domain.member.vo.MemberId, com.tastyhouse.domain.shop.vo.ShopId, java.time.LocalDate, java.time.LocalTime, java.lang.Integer, java.lang.String, boolean)",
        "com.tastyhouse.application.member.service.MemberRegistrationService.signUp(java.lang.String, java.lang.String, java.lang.String, java.lang.String, com.tastyhouse.domain.member.model.MemberGender, java.lang.Integer, java.lang.String, boolean, boolean, boolean, java.lang.String)",
        "com.tastyhouse.application.member.service.MemberRegistrationService.signUpSocial(java.lang.String, java.lang.String, java.lang.String, com.tastyhouse.domain.member.model.MemberGender, java.lang.Integer, java.lang.String, boolean, boolean, boolean, java.lang.String)",
        "com.tastyhouse.application.member.referral.service.ReferralRegistrationService.register(com.tastyhouse.domain.member.vo.MemberId, com.tastyhouse.domain.member.vo.MemberId)",
        "com.tastyhouse.application.phoneverification.service.SmsVerificationService.issue(java.lang.String)",
        "com.tastyhouse.application.emailverification.service.MailVerificationService.issue(java.lang.String, com.tastyhouse.domain.emailverification.model.MailVerificationPurpose)",
        "com.tastyhouse.application.product.service.ProductRegistrationService.createProduct(com.tastyhouse.domain.shop.vo.ShopId, com.tastyhouse.domain.product.vo.ProductCategoryId, java.lang.String, java.lang.String, java.lang.Integer, java.lang.Integer, java.math.BigDecimal, java.lang.Double, java.lang.Integer, boolean, java.lang.Integer, boolean, boolean, java.lang.Integer, boolean, java.lang.String, boolean)",
        "com.tastyhouse.application.product.service.ProductRegistrationService.saveProductOption(com.tastyhouse.domain.product.vo.ProductOptionGroupId, java.lang.String, java.lang.Integer, java.lang.Integer, boolean, boolean, java.lang.Integer, java.lang.Integer)",
        "com.tastyhouse.application.shop.service.ShopLifecycleService.createShop(java.lang.Long, java.lang.Long, java.lang.Long, java.lang.String, java.math.BigDecimal, java.math.BigDecimal, java.lang.String, java.lang.String, java.lang.String, java.lang.Long)",
        "com.tastyhouse.application.review.service.ReviewBlindRequestService.request(java.lang.Long, java.lang.Long, java.lang.Long, com.tastyhouse.domain.review.model.ReviewBlindReason, java.lang.String, java.util.List)",
        "com.tastyhouse.application.review.service.ReviewLifecycleService.register(com.tastyhouse.domain.shop.vo.ShopId, com.tastyhouse.domain.product.vo.ProductId, com.tastyhouse.domain.member.vo.MemberId, com.tastyhouse.domain.order.vo.OrderId, java.lang.Integer, java.lang.Integer, java.lang.Integer, java.lang.String, java.util.List, java.util.List, boolean, java.lang.Integer, java.lang.String)",
        "com.tastyhouse.application.shop.service.ShopDeliveryAreaAdjustmentService.request(com.tastyhouse.domain.shop.vo.ShopId, java.lang.String, java.lang.String, java.lang.String, java.lang.String, com.tastyhouse.domain.file.vo.UploadedFileId, com.tastyhouse.domain.shop.model.ShopChangeActor)",
        "com.tastyhouse.application.shop.service.ShopImageApprovalService.requestImageChange(java.lang.Long, com.tastyhouse.domain.shop.model.ShopImageType, java.lang.Long, com.tastyhouse.domain.shop.model.ShopChangeActor)",
        "com.tastyhouse.application.shop.service.ShopMenuCollectionImageService.register(com.tastyhouse.domain.shop.vo.ShopId, com.tastyhouse.domain.file.vo.UploadedFileId)",
        "com.tastyhouse.application.product.service.ProductImageApprovalService.requestImageChange(com.tastyhouse.domain.product.vo.ProductId, com.tastyhouse.domain.file.vo.UploadedFileId)",
        "com.tastyhouse.application.product.service.ProductRepresentativeApprovalService.requestRepresentative(com.tastyhouse.domain.shop.vo.ShopId, java.util.List)",
        "com.tastyhouse.application.product.service.ProductVegetarianApprovalService.requestVegetarian(com.tastyhouse.domain.product.vo.ProductId, com.tastyhouse.domain.product.model.VegetarianType, java.lang.String, java.lang.String, java.util.Set)",
        "com.tastyhouse.application.product.service.StorePriceVerificationService.request(com.tastyhouse.domain.shop.vo.ShopId, com.tastyhouse.domain.file.vo.UploadedFileId, java.util.List, java.lang.Long)"
    );

    private static final Set<String> CALLER_LOCKED = Set.of(
        "com.tastyhouse.application.order.service.OrderTransitionService.changeStatus(com.tastyhouse.domain.order.model.Order, com.tastyhouse.domain.order.model.OrderStatus)",
        "com.tastyhouse.application.order.service.OrderTransitionService.confirm(com.tastyhouse.domain.order.model.Order)",
        "com.tastyhouse.application.order.service.OrderTransitionService.cancel(com.tastyhouse.domain.order.model.Order)",
        "com.tastyhouse.application.payment.service.PaymentBenefitSettlementService.complete(com.tastyhouse.domain.payment.model.PaymentBenefitSettlement, java.time.LocalDateTime)",
        "com.tastyhouse.application.payment.service.PaymentBenefitSettlementService.voidEarn(com.tastyhouse.domain.payment.model.PaymentBenefitSettlement, java.time.LocalDateTime)",
        "com.tastyhouse.application.member.referral.service.ReferralRewardCompletionService.complete(com.tastyhouse.domain.member.referral.vo.ReferralId)"
    );

    private final JavaClasses classes = new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("com.tastyhouse.application");

    private final Map<String, ContendedPorts> contended = discoverContendedPorts();

    @Test
    void contendedPortsShouldMatchRegistry() {
        assertThat(contended.keySet())
            .as("port.out.write의 *LoadPort에 *ForUpdate 조회가 있는 애그리거트가 등록 목록과 달라졌다. "
                + "잠금 조회를 지웠다면 보호가 사라진 것이고, 새로 만들었다면 등록 목록에 추가한다")
            .containsExactlyInAnyOrderElementsOf(CONTENDED_AGGREGATES);
    }

    @Test
    void contendedSavesShouldLoadWithLock() {
        List<String> violations = new ArrayList<>();
        for (JavaMethod method : checkedMethods()) {
            if (INSERT_ONLY.contains(method.getFullName()) || CALLER_LOCKED.contains(method.getFullName())) {
                continue;
            }
            violations.addAll(violationsOf(method));
        }

        assertThat(violations)
            .as("경합 애그리거트를 저장하는 메서드는 같은 클래스 안에서 그 애그리거트의 *ForUpdate 조회로 읽어야 하고, "
                + "잠그지 않는 조회로 같은 애그리거트를 읽으면 안 된다(backend/docs/conventions/persistence.md의 경합 값 쓰기 규칙). "
                + "새 행만 저장하거나 호출자가 잠근 객체를 받는다면 INSERT_ONLY·CALLER_LOCKED 봉인 목록 기준을 확인한다")
            .isEmpty();
    }

    @Test
    void sealedMethodsShouldNotBeStale() {
        Map<String, JavaMethod> methodsByName = classes.stream()
            .flatMap(javaClass -> javaClass.getMethods().stream())
            .collect(Collectors.toMap(JavaMethod::getFullName, method -> method, (left, right) -> left));

        List<String> stale = new ArrayList<>();
        Set<String> sealed = new TreeSet<>(INSERT_ONLY);
        sealed.addAll(CALLER_LOCKED);
        for (String fullName : sealed) {
            JavaMethod method = methodsByName.get(fullName);
            if (method == null) {
                stale.add(fullName + " : 메서드가 없다");
                continue;
            }
            if (violationsOf(method).isEmpty()) {
                stale.add(fullName + " : 봉인을 풀어도 위반이 아니다");
            }
        }

        assertThat(stale).as("봉인 목록에 필요 없어진 항목이 있다").isEmpty();
    }

    @Test
    void contendedSaveMethodsExist() {
        long saveMethods = checkedMethods().stream()
            .filter(method -> !savedAggregates(reachableAccesses(method, Set.of())).isEmpty())
            .count();

        assertThat(saveMethods).isGreaterThanOrEqualTo(MIN_CONTENDED_SAVE_METHODS);
    }

    private List<JavaMethod> checkedMethods() {
        return classes.stream()
            .filter(javaClass -> !javaClass.isInterface())
            .flatMap(javaClass -> javaClass.getMethods().stream())
            .filter(method -> !method.getModifiers().contains(JavaModifier.PRIVATE))
            .filter(method -> !method.getModifiers().contains(JavaModifier.SYNTHETIC))
            .filter(method -> !method.getModifiers().contains(JavaModifier.BRIDGE))
            .toList();
    }

    private List<String> violationsOf(JavaMethod method) {
        List<AccessTarget.CodeUnitAccessTarget> accesses = reachableAccesses(method, Set.of(method.getFullName()));
        List<String> violations = new ArrayList<>();
        for (String aggregate : savedAggregates(accesses)) {
            ContendedPorts ports = contended.get(aggregate);
            boolean locked = accesses.stream()
                .anyMatch(target -> target.getName().endsWith(LOCK_SUFFIX) && returnsAggregate(target, ports.aggregate()));
            List<String> unlockedLoads = accesses.stream()
                .filter(target -> !target.getName().endsWith(LOCK_SUFFIX))
                .filter(target -> !topLevelName(target.getOwner()).equals(topLevelName(method.getOwner())))
                .filter(target -> !target.getOwner().equals(ports.savePort()))
                .filter(target -> !target.getOwner().getPackageName().startsWith(DOMAIN_PACKAGE))
                .filter(target -> returnsAggregate(target, ports.aggregate()))
                .map(target -> target.getOwner().getSimpleName() + "#" + target.getName())
                .distinct()
                .toList();
            if (!locked) {
                violations.add(method.getFullName() + " : " + aggregate + "를 저장하지만 " + aggregate + "의 *ForUpdate 조회가 없다");
            }
            if (!unlockedLoads.isEmpty()) {
                violations.add(method.getFullName() + " : " + aggregate + "를 잠그지 않는 조회로 읽는다 " + unlockedLoads);
            }
        }
        return violations;
    }

    private Set<String> savedAggregates(List<AccessTarget.CodeUnitAccessTarget> accesses) {
        Set<String> saved = new TreeSet<>();
        for (AccessTarget.CodeUnitAccessTarget target : accesses) {
            if (!SAVE_METHOD_NAMES.contains(target.getName())) {
                continue;
            }
            contended.forEach((aggregate, ports) -> {
                if (target.getOwner().equals(ports.savePort())) {
                    saved.add(aggregate);
                }
            });
        }
        return saved;
    }

    private List<AccessTarget.CodeUnitAccessTarget> reachableAccesses(JavaMethod root, Set<String> unsealedRoots) {
        List<AccessTarget.CodeUnitAccessTarget> accesses = new ArrayList<>();
        Set<String> visited = new HashSet<>();
        Deque<JavaCodeUnit> pending = new ArrayDeque<>();
        pending.push(root);
        while (!pending.isEmpty()) {
            JavaCodeUnit current = pending.pop();
            if (!visited.add(current.getFullName())) {
                continue;
            }
            if (INSERT_ONLY.contains(current.getFullName()) && !unsealedRoots.contains(current.getFullName())) {
                continue;
            }
            List<AccessTarget.CodeUnitAccessTarget> targets = new ArrayList<>();
            current.getMethodCallsFromSelf().forEach(call -> targets.add(call.getTarget()));
            current.getMethodReferencesFromSelf().forEach(reference -> targets.add(reference.getTarget()));
            for (AccessTarget.CodeUnitAccessTarget target : targets) {
                accesses.add(target);
                if (target.getOwner().equals(root.getOwner())) {
                    target.resolveMember().ifPresent(pending::push);
                }
            }
        }
        return accesses;
    }

    private static String topLevelName(JavaClass javaClass) {
        String fullName = javaClass.getFullName();
        int nested = fullName.indexOf('$');
        return nested < 0 ? fullName : fullName.substring(0, nested);
    }

    private static boolean returnsAggregate(AccessTarget.CodeUnitAccessTarget target, JavaClass aggregate) {
        Optional<? extends JavaCodeUnit> resolved = target.resolveMember();
        if (resolved.isPresent()) {
            return resolved.get().getReturnType().getAllInvolvedRawTypes().contains(aggregate);
        }
        return target.getRawReturnType().equals(aggregate);
    }

    private Map<String, ContendedPorts> discoverContendedPorts() {
        Map<String, ContendedPorts> discovered = new LinkedHashMap<>();
        classes.stream()
            .filter(JavaClass::isInterface)
            .filter(port -> port.getPackageName().endsWith(WRITE_PORT_PACKAGE_SEGMENT))
            .filter(port -> port.getSimpleName().endsWith(LOAD_PORT_SUFFIX))
            .filter(port -> port.getMethods().stream().anyMatch(method -> method.getName().endsWith(LOCK_SUFFIX)))
            .forEach(loadPort -> {
                String savePortName = loadPort.getFullName()
                    .substring(0, loadPort.getFullName().length() - LOAD_PORT_SUFFIX.length()) + SAVE_PORT_SUFFIX;
                JavaClass savePort = classes.get(savePortName);
                JavaClass aggregate = savePort.getMethods().stream()
                    .filter(method -> method.getName().equals("save"))
                    .map(method -> method.getRawParameterTypes().get(0))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(savePortName + "에 save 메서드가 없다"));
                discovered.put(aggregate.getSimpleName(), new ContendedPorts(aggregate, loadPort, savePort));
            });
        return discovered;
    }

    private record ContendedPorts(JavaClass aggregate, JavaClass loadPort, JavaClass savePort) {
    }
}
