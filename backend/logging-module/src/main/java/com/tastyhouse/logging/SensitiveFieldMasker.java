package com.tastyhouse.logging;

import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
class SensitiveFieldMasker {

    private static final Logger log = LoggerFactory.getLogger(SensitiveFieldMasker.class);
    private static final String MASKED = "***";

    private static final String MASKING_FAILED = "[마스킹 실패: 본문 생략]";

    private static final List<String> SENSITIVE_SUFFIXES = List.of(
            "password", "passwordconfirm", "token", "phone", "phonenumber", "email", "accountnumber"
    );

    private static final Set<String> SENSITIVE_EXACT_FIELDS = Set.of(
            "verificationCode", "cardNumber", "cvv", "privateKey", "secret", "paymentKey", "code"
    );

    private final ObjectMapper objectMapper;

    public SensitiveFieldMasker(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String mask(Object target) {
        if (target == null) {
            return "null";
        }
        try {
            JsonNode node = objectMapper.valueToTree(target);
            maskNode(node);
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            log.debug("로그 마스킹 처리 실패: {}", e.getMessage());
            return "[직렬화 실패]";
        }
    }

    public String maskJson(String rawJson) {
        try {
            JsonNode node = objectMapper.readTree(rawJson);
            maskNode(node);
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            log.debug("본문 마스킹 처리 실패: {}", e.getClass().getSimpleName());
            return MASKING_FAILED;
        }
    }

    static boolean isSensitive(String fieldName) {
        if (SENSITIVE_EXACT_FIELDS.contains(fieldName)) {
            return true;
        }
        String lowerCased = fieldName.toLowerCase(Locale.ROOT);
        return SENSITIVE_SUFFIXES.stream().anyMatch(lowerCased::endsWith);
    }

    private void maskNode(JsonNode node) {
        if (node.isArray()) {
            node.forEach(this::maskNode);
            return;
        }
        if (!node.isObject()) {
            return;
        }
        ObjectNode objectNode = (ObjectNode) node;
        objectNode.properties().forEach(entry -> {
            if (isSensitive(entry.getKey())) {
                objectNode.put(entry.getKey(), MASKED);
            } else {
                maskNode(entry.getValue());
            }
        });
    }
}
