package com.tastyhouse.application.architecture;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

import com.tastyhouse.application.shared.exception.ResourceNotFoundException;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static org.assertj.core.api.Assertions.assertThat;

class LoadPortRequiredLookupRulesTest {

    private static final String WRITE_PORT_PACKAGE = "com.tastyhouse.application..port.out.write..";
    private static final String LOAD_PORT_SUFFIX = "LoadPort";
    private static final String LOAD_PREFIX = "load";
    private static final String FIND_PREFIX = "find";

    private final JavaClasses classes = new ClassFileImporter()
        .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
        .importPackages("com.tastyhouse.application");

    @Test
    void loadMethodsShouldBeDefaultDelegatesOfFind() {
        List<String> violations = loadMethods().stream()
            .flatMap(method -> violationsOf(method).stream())
            .sorted()
            .toList();

        assertThat(violations)
            .as("LoadPort의 load…는 같은 파라미터의 짝 find…(Optional)를 부르고 없으면 ResourceNotFoundException을 던지는 default 메서드다"
                + "(backend/docs/conventions/ports-cqrs.md의 필수 조회 규칙)")
            .isEmpty();
    }

    @Test
    void defaultMethodsShouldBeNamedLoad() {
        List<String> violations = loadPortMethods().stream()
            .filter(method -> !method.getModifiers().contains(JavaModifier.ABSTRACT))
            .filter(method -> !method.getModifiers().contains(JavaModifier.SYNTHETIC))
            .filter(method -> !method.getName().startsWith(LOAD_PREFIX))
            .map(JavaMethod::getFullName)
            .sorted()
            .toList();

        assertThat(violations)
            .as("LoadPort의 default 메서드는 필수 조회 load…뿐이다 — 다른 이름은 위임·404 검사와 계약 테스트를 비켜 간다"
                + "(backend/docs/conventions/ports-cqrs.md의 필수 조회 규칙)")
            .isEmpty();
    }

    @Test
    void loadMethodsExist() {
        assertThat(loadMethods()).as("load… 메서드가 0건이면 규칙이 공허하게 통과한다").isNotEmpty();
    }

    private List<JavaMethod> loadMethods() {
        return loadPortMethods().stream()
            .filter(method -> method.getName().startsWith(LOAD_PREFIX))
            .toList();
    }

    private List<JavaMethod> loadPortMethods() {
        return classes.stream()
            .filter(JavaClass::isInterface)
            .filter(resideInAPackage(WRITE_PORT_PACKAGE))
            .filter(port -> port.getSimpleName().endsWith(LOAD_PORT_SUFFIX))
            .flatMap(port -> port.getMethods().stream())
            .toList();
    }

    private static List<String> violationsOf(JavaMethod load) {
        List<String> violations = new ArrayList<>();
        if (load.getModifiers().contains(JavaModifier.ABSTRACT)) {
            violations.add(load.getFullName() + " : default 메서드가 아니다");
        }

        String findName = FIND_PREFIX + load.getName().substring(LOAD_PREFIX.length());
        List<String> parameterTypes = load.getRawParameterTypes().stream().map(JavaClass::getName).toList();
        Optional<JavaMethod> find = load.getOwner().tryGetMethod(findName, parameterTypes.toArray(String[]::new));
        if (find.isEmpty()) {
            violations.add(load.getFullName() + " : 같은 파라미터의 짝 " + findName + "가 없다");
        } else if (!find.get().getRawReturnType().isEquivalentTo(Optional.class)) {
            violations.add(load.getFullName() + " : 짝 " + findName + "가 Optional을 돌려주지 않는다");
        }

        List<JavaMethodCall> portCalls = load.getMethodCallsFromSelf().stream()
            .filter(call -> call.getTargetOwner().equals(load.getOwner()))
            .toList();
        boolean delegatesOnlyToFind = portCalls.size() == 1
            && portCalls.getFirst().getName().equals(findName)
            && portCalls.getFirst().getTarget().getRawParameterTypes().stream().map(JavaClass::getName).toList().equals(parameterTypes);
        if (!delegatesOnlyToFind) {
            violations.add(load.getFullName() + " : 본문이 부르는 포트 메서드가 짝 " + findName + " 하나가 아니다");
        }

        boolean throwsNotFound = load.getConstructorCallsFromSelf().stream()
            .anyMatch(call -> call.getTargetOwner().isEquivalentTo(ResourceNotFoundException.class));
        if (!throwsNotFound) {
            violations.add(load.getFullName() + " : ResourceNotFoundException을 던지지 않는다");
        }
        return violations;
    }
}
