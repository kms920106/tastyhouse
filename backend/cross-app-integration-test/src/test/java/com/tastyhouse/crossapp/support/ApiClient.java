package com.tastyhouse.crossapp.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public final class ApiClient {

    private static final String MEMBER = "member";
    private static final String ADMIN = "admin";

    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);
    private static final String CANCEL_REASON = "고객 단순 변심";

    private final HttpClient http = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(10))
        .build();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String webBaseUrl;
    private final String adminBaseUrl;
    private String memberToken;
    private String adminToken;

    ApiClient(String webBaseUrl, String adminBaseUrl) {
        this.webBaseUrl = webBaseUrl;
        this.adminBaseUrl = adminBaseUrl;
    }

    ApiResult memberLogin(String username, String password) {
        ApiResult result = send(MEMBER, "POST", webBaseUrl + "/api/auth/v1/login", null, loginBody(username, password));
        memberToken = accessToken(result);
        return result;
    }

    ApiResult adminLogin(String username, String password) {
        ApiResult result = send(ADMIN, "POST", adminBaseUrl + "/api/auth/v1/login", null, loginBody(username, password));
        adminToken = accessToken(result);
        return result;
    }

    public ApiResult memberCancel(long paymentId) {
        Map<String, Object> body = Map.of("cancelReason", CANCEL_REASON);
        return send(MEMBER, "POST", webBaseUrl + "/api/payments/v1/" + paymentId + "/cancel", memberToken, body);
    }

    public ApiResult adminCancel(long orderId) {
        return adminChangeStatus(orderId, "CANCELLED");
    }

    public ApiResult adminChangeStatus(long orderId, String status) {
        Map<String, Object> body = Map.of("status", status);
        return send(ADMIN, "PATCH", adminBaseUrl + "/api/orders/v1/" + orderId + "/status", adminToken, body);
    }

    private static Map<String, Object> loginBody(String username, String password) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", username);
        body.put("password", password);
        body.put("rememberMe", false);
        return body;
    }

    private String accessToken(ApiResult result) {
        if (!result.isOk()) {
            return null;
        }
        return readTree(result.body()).path("data").path("accessToken").asText(null);
    }

    private ApiResult send(String actor, String method, String url, String token, Map<String, Object> body) {
        try {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(REQUEST_TIMEOUT)
                .header("Content-Type", "application/json")
                .method(method, HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body), StandardCharsets.UTF_8));
            if (token != null) {
                builder.header("Authorization", "Bearer " + token);
            }
            HttpResponse<String> response = http.send(builder.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new ApiResult(actor, response.statusCode(), code(response.body()), response.body());
        } catch (IOException e) {
            throw new UncheckedIOException(actor + " " + method + " " + url + " 호출 실패", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(actor + " " + method + " " + url + " 호출 중 인터럽트", e);
        }
    }

    private String code(String responseBody) {
        JsonNode root = readTree(responseBody);
        JsonNode dataCode = root.path("data").path("code");
        if (dataCode.isTextual()) {
            return dataCode.asText();
        }
        JsonNode errorCode = root.path("errorCode");
        return errorCode.isTextual() ? errorCode.asText() : null;
    }

    private JsonNode readTree(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(responseBody);
        } catch (JsonProcessingException e) {
            return objectMapper.createObjectNode();
        }
    }
}
