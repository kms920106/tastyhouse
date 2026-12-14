package com.tastyhouse.application.architecture;

import java.util.ArrayList;
import java.util.List;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import com.tastyhouse.architecture.ModuleOrigin;

import static org.assertj.core.api.Assertions.assertThat;

class AdminCancellationActorRulesTest {

    private static final String ACTOR = "com.tastyhouse.application.payment.service.PaymentCancellationActor";
    private static final String PROCESSOR = "com.tastyhouse.application.payment.service.PaymentCancellationProcessor";

    private final JavaClasses classes = new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("com.tastyhouse.application");

    @Test
    void adminActorShouldOnlyBeCreatedByProcessor() {
        List<String> violations = new ArrayList<>();
        for (JavaClass javaClass : classes) {
            for (JavaMethodCall call : javaClass.getMethodCallsFromSelf()) {
                if (isTarget(call.getTargetOwner(), ACTOR) && call.getName().equals("admin")
                    && !javaClass.getName().equals(PROCESSOR)) {
                    violations.add(call.getDescription());
                }
            }
            for (JavaConstructorCall call : javaClass.getConstructorCallsFromSelf()) {
                if (isTarget(call.getTargetOwner(), ACTOR) && !javaClass.getName().equals(ACTOR)) {
                    violations.add(call.getDescription());
                }
            }
        }

        assertThat(violations)
            .as("관리자 행위자는 소유권 검증을 생략하므로 PaymentCancellationProcessor#cancelByAdmin 안에서만 만든다")
            .isEmpty();
    }

    @Test
    void cancelByAdminShouldOnlyBeCalledFromAdminApplication() {
        List<String> violations = new ArrayList<>();
        int adminCallers = 0;
        for (JavaClass javaClass : classes) {
            for (JavaMethodCall call : javaClass.getMethodCallsFromSelf()) {
                if (!isTarget(call.getTargetOwner(), PROCESSOR) || !call.getName().equals("cancelByAdmin")) {
                    continue;
                }
                if (ModuleOrigin.isFrom(javaClass, ModuleOrigin.ADMIN)) {
                    adminCallers++;
                } else {
                    violations.add(call.getDescription());
                }
            }
        }

        assertThat(violations)
            .as("관리자 취소는 소유권 검증 없이 남의 주문을 취소하므로 admin-application만 호출한다")
            .isEmpty();
        assertThat(adminCallers)
            .as("admin 호출부가 없으면 규칙이 공허하게 통과한다")
            .isPositive();
    }

    private static boolean isTarget(JavaClass owner, String fullName) {
        return owner.getName().equals(fullName);
    }
}
