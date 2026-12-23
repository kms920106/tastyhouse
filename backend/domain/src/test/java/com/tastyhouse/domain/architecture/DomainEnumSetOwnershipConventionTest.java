package com.tastyhouse.domain.architecture;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DomainEnumSetOwnershipConventionTest {

    private static final Set<String> EXCLUDED_DIRECTORIES = Set.of("build", "bin", ".gradle");

    private static final int MINIMUM_SCANNED_FILES = 3000;

    private static final Pattern ENUM_DECLARATION = Pattern.compile("\\bpublic\\s+enum\\s+(\\w+)");

    private static final Pattern COLLECTION_FACTORY = Pattern.compile("\\b(?:List\\.of|Set\\.of|EnumSet\\.of|Arrays\\.asList)\\s*\\(");

    private static final Pattern LOGICAL_OPERATOR = Pattern.compile("\\|\\||&&");

    private static final String RULE_GUIDE =
        "backend/docs/conventions/domain-model.md의 '도메인 상태 집합 소유 규칙' 절을 따라 "
            + "상수 둘 이상의 집합은 도메인 enum의 xxxStatuses()·isXxx() 메서드로 옮긴다";

    @Test
    @DisplayName("domain 밖 코드는 도메인 enum 상수 둘 이상의 집합을 직접 만들지 않는다")
    void domainEnumSetsAreOwnedByEnums() throws IOException {
        Path backendRoot = findBackendRoot();
        Set<String> domainEnums = collectDomainEnums(backendRoot);
        List<Path> targetFiles = collectTargetFiles(backendRoot);

        List<String> violations = new ArrayList<>();
        for (Path file : targetFiles) {
            for (String expression : violatingExpressions(read(file), domainEnums)) {
                violations.add(backendRoot.getParent().relativize(file) + " : " + expression);
            }
        }

        assertThat(domainEnums)
            .as("도메인 enum 목록이 비었다. backend 루트(%s)를 잘못 찾았을 수 있다", backendRoot)
            .isNotEmpty();
        assertThat(targetFiles.size())
            .as("스캔한 java 파일 수가 너무 적다. backend 루트(%s)를 잘못 찾았을 수 있다", backendRoot)
            .isGreaterThan(MINIMUM_SCANNED_FILES);
        assertThat(violations)
            .as(RULE_GUIDE)
            .isEmpty();
    }

    @Test
    @DisplayName("name() 호출이 겹친 컬렉션 팩토리 인자도 위반으로 판정한다")
    void nestedParenthesesInFactoryArgumentsAreViolations() {
        String source = "class A {\n\n    void m() {\n"
            + "        List<String> s = List.of(\n"
            + "            OrderStatus.PENDING.name(), OrderStatus.CONFIRMED.name()\n"
            + "        );\n    }\n}\n";
        assertThat(violatingExpressions(source, Set.of("OrderStatus"))).hasSize(1);
    }

    @Test
    @DisplayName("여러 줄에 걸친 비교 체인을 위반으로 판정한다")
    void multiLineComparisonChainIsViolation() {
        String source = "class A {\n\n    boolean m(PaymentStatus s) {\n"
            + "        return s != PaymentStatus.PENDING\n"
            + "            && s != PaymentStatus.FAILED;\n    }\n}\n";
        assertThat(violatingExpressions(source, Set.of("PaymentStatus"))).hasSize(1);
    }

    @Test
    @DisplayName("exhaustive switch의 case 묶음은 위반이 아니다")
    void exhaustiveSwitchIsCompliant() {
        String source = "class A {\n\n    boolean m(ReleaseTarget t) {\n"
            + "        return switch (t) {\n"
            + "            case SOLD_OUT, ALL -> true;\n"
            + "            case HIDDEN -> false;\n"
            + "        };\n    }\n}\n";
        assertThat(violatingExpressions(source, Set.of("ReleaseTarget"))).isEmpty();
    }

    @Test
    @DisplayName("도메인 enum이 아닌 enum의 비교 체인은 위반이 아니다")
    void nonDomainEnumChainIsCompliant() {
        String source = "class A {\n\n    boolean m(PgConfirmFailure f) {\n"
            + "        return f == PgConfirmFailure.TIMEOUT || f == PgConfirmFailure.NETWORK;\n    }\n}\n";
        assertThat(violatingExpressions(source, Set.of("PaymentStatus"))).isEmpty();
    }

    @Test
    @DisplayName("상수 하나와의 비교는 위반이 아니다")
    void singleConstantComparisonIsCompliant() {
        String source = "class A {\n\n    boolean m(OrderStatus s, boolean b) {\n"
            + "        return s == OrderStatus.PENDING && b;\n    }\n"
            + "    List<String> n() {\n        return List.of(OrderStatus.PENDING.name());\n    }\n}\n";
        assertThat(violatingExpressions(source, Set.of("OrderStatus"))).isEmpty();
    }

    @Test
    @DisplayName("문자열과 주석 안의 상수 나열은 판정하지 않는다")
    void literalsAndCommentsAreIgnored() {
        String source = "class A {\n\n"
            + "    String s = \"List.of(OrderStatus.PENDING, OrderStatus.CONFIRMED)\";\n"
            + "    /* s == OrderStatus.PENDING || s == OrderStatus.CONFIRMED; */\n"
            + "}\n";
        assertThat(violatingExpressions(source, Set.of("OrderStatus"))).isEmpty();
    }

    static List<String> violatingExpressions(String source, Set<String> domainEnums) {
        String code = stripLiteralsAndComments(source);
        Pattern constantReference = constantReferencePattern(domainEnums);
        List<String> violations = new ArrayList<>();
        violations.addAll(factoryViolations(code, constantReference));
        violations.addAll(comparisonChainViolations(code, constantReference));
        return violations;
    }

    private static List<String> factoryViolations(String code, Pattern constantReference) {
        List<String> violations = new ArrayList<>();
        Matcher factory = COLLECTION_FACTORY.matcher(code);
        while (factory.find()) {
            int open = factory.end() - 1;
            int close = matchingParenthesis(code, open);
            String arguments = code.substring(open + 1, close);
            if (hasRepeatedEnum(countReferences(arguments, constantReference, false))) {
                violations.add(collapse(code.substring(factory.start(), Math.min(close + 1, code.length()))));
            }
        }
        return violations;
    }

    private static List<String> comparisonChainViolations(String code, Pattern constantReference) {
        List<String> violations = new ArrayList<>();
        for (String statement : code.split("[;{}]")) {
            if (!LOGICAL_OPERATOR.matcher(statement).find()) {
                continue;
            }
            if (hasRepeatedEnum(countReferences(statement, constantReference, true))) {
                violations.add(collapse(statement));
            }
        }
        return violations;
    }

    private static Map<String, Integer> countReferences(String text, Pattern constantReference, boolean comparisonsOnly) {
        Map<String, Integer> counts = new HashMap<>();
        Matcher reference = constantReference.matcher(text);
        while (reference.find()) {
            if (comparisonsOnly && !isComparisonOperand(text, reference.start(), reference.end())) {
                continue;
            }
            counts.merge(reference.group(1), 1, Integer::sum);
        }
        return counts;
    }

    private static boolean isComparisonOperand(String text, int start, int end) {
        String before = text.substring(0, start).stripTrailing();
        String after = text.substring(end).stripLeading();
        return before.endsWith("==") || before.endsWith("!=") || after.startsWith("==") || after.startsWith("!=");
    }

    private static boolean hasRepeatedEnum(Map<String, Integer> counts) {
        return counts.values().stream().anyMatch(count -> count >= 2);
    }

    private static Pattern constantReferencePattern(Set<String> domainEnums) {
        String alternatives = domainEnums.stream().map(Pattern::quote).collect(Collectors.joining("|"));
        return Pattern.compile("(?<![\\w$])(" + alternatives + ")\\.([A-Z][A-Z0-9_]*)\\b(?!\\s*\\()");
    }

    private static int matchingParenthesis(String code, int open) {
        int depth = 0;
        for (int i = open; i < code.length(); i++) {
            char ch = code.charAt(i);
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return code.length();
    }

    private static String collapse(String text) {
        return text.strip().replaceAll("\\s+", " ");
    }

    static String stripLiteralsAndComments(String source) {
        StringBuilder result = new StringBuilder(source.length());
        int length = source.length();
        int i = 0;
        while (i < length) {
            char ch = source.charAt(i);
            if (source.startsWith("\"\"\"", i)) {
                int end = i + 3;
                while (end < length && !source.startsWith("\"\"\"", end)) {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(end + 3, length);
                appendBlanked(result, source, i, end);
                i = end;
            } else if (ch == '"' || ch == '\'') {
                int end = i + 1;
                while (end < length && source.charAt(end) != ch && source.charAt(end) != '\n') {
                    end += source.charAt(end) == '\\' ? 2 : 1;
                }
                end = Math.min(end + 1, length);
                appendBlanked(result, source, i, end);
                i = end;
            } else if (source.startsWith("//", i)) {
                int end = source.indexOf('\n', i);
                end = end < 0 ? length : end;
                appendBlanked(result, source, i, end);
                i = end;
            } else if (source.startsWith("/*", i)) {
                int end = source.indexOf("*/", i + 2);
                end = end < 0 ? length : end + 2;
                appendBlanked(result, source, i, end);
                i = end;
            } else {
                result.append(ch);
                i++;
            }
        }
        return result.toString();
    }

    private static void appendBlanked(StringBuilder result, String source, int start, int end) {
        for (int k = start; k < end; k++) {
            result.append(source.charAt(k) == '\n' ? '\n' : ' ');
        }
    }

    private static Set<String> collectDomainEnums(Path backendRoot) throws IOException {
        Path domainMain = backendRoot.resolve("domain/src/main/java");
        Set<String> enums = new TreeSet<>();
        try (Stream<Path> paths = Files.walk(domainMain)) {
            for (Path file : paths.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (isErrorCatalog(domainMain.relativize(file))) {
                    continue;
                }
                Matcher declaration = ENUM_DECLARATION.matcher(stripLiteralsAndComments(read(file)));
                while (declaration.find()) {
                    enums.add(declaration.group(1));
                }
            }
        }
        return enums;
    }

    private static boolean isErrorCatalog(Path relativePath) {
        for (Path segment : relativePath) {
            if (segment.toString().equals("exception")) {
                return true;
            }
        }
        return false;
    }

    private static List<Path> collectTargetFiles(Path backendRoot) throws IOException {
        Path domainSources = backendRoot.resolve("domain/src");
        try (Stream<Path> paths = Files.walk(backendRoot)) {
            return paths
                .filter(path -> path.getFileName().toString().endsWith(".java"))
                .filter(path -> !path.startsWith(domainSources))
                .filter(path -> isOutsideExcludedDirectories(backendRoot.relativize(path)))
                .filter(DomainEnumSetOwnershipConventionTest::isProductionOrFixtureSource)
                .filter(Files::isRegularFile)
                .sorted(Comparator.naturalOrder())
                .toList();
        }
    }

    private static boolean isProductionOrFixtureSource(Path path) {
        String normalized = path.toString().replace('\\', '/');
        return normalized.contains("/src/main/") || normalized.contains("/src/testFixtures/");
    }

    private static boolean isOutsideExcludedDirectories(Path relativePath) {
        for (Path segment : relativePath) {
            if (EXCLUDED_DIRECTORIES.contains(segment.toString())) {
                return false;
            }
        }
        return true;
    }

    private static Path findBackendRoot() {
        Path current = Path.of("").toAbsolutePath();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("settings.gradle"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("settings.gradle이 있는 backend 루트를 찾지 못했다: " + Path.of("").toAbsolutePath());
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
