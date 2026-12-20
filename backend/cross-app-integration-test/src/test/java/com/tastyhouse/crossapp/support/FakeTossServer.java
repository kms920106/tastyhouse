package com.tastyhouse.crossapp.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

public final class FakeTossServer {

    private static final String CANCEL_PREFIX = "/v1/payments/";
    private static final String CANCEL_SUFFIX = "/cancel";
    private static final String LOOKUP_PREFIX = "/v1/payments/orders/";
    private static final Duration MAX_HOLD = Duration.ofSeconds(8);

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<FakeTossCancelRequest> cancelRequests = new CopyOnWriteArrayList<>();
    private final Map<String, String> orderIdByPaymentKey = new ConcurrentHashMap<>();
    private final Map<String, Integer> amountByPaymentKey = new ConcurrentHashMap<>();
    private final AtomicInteger lookupCount = new AtomicInteger();
    private final AtomicBoolean holdNextCancel = new AtomicBoolean();
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final HttpServer server;
    private volatile CountDownLatch cancelEntered = new CountDownLatch(1);
    private volatile CountDownLatch cancelRelease = new CountDownLatch(0);

    private FakeTossServer(HttpServer server) {
        this.server = server;
    }

    static FakeTossServer start() {
        try {
            HttpServer httpServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            FakeTossServer fake = new FakeTossServer(httpServer);
            httpServer.createContext("/", fake::handle);
            httpServer.setExecutor(fake.executor);
            httpServer.start();
            return fake;
        } catch (IOException e) {
            throw new UncheckedIOException("가짜 토스 서버 기동 실패", e);
        }
    }

    String baseUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    void stop() {
        cancelRelease.countDown();
        server.stop(0);
        executor.shutdownNow();
    }

    public void registerPayment(String paymentKey, String pgOrderId, int amount) {
        orderIdByPaymentKey.put(paymentKey, pgOrderId);
        amountByPaymentKey.put(paymentKey, amount);
    }

    public void holdCancel() {
        cancelEntered = new CountDownLatch(1);
        cancelRelease = new CountDownLatch(1);
        holdNextCancel.set(true);
    }

    public boolean awaitCancelEntered(Duration timeout) throws InterruptedException {
        return cancelEntered.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    public void releaseCancel() {
        cancelRelease.countDown();
    }

    public List<FakeTossCancelRequest> cancelRequests() {
        return List.copyOf(cancelRequests);
    }

    public int lookupCount() {
        return lookupCount.get();
    }

    void reset() {
        holdNextCancel.set(false);
        cancelRelease.countDown();
        cancelRequests.clear();
        orderIdByPaymentKey.clear();
        amountByPaymentKey.clear();
        lookupCount.set(0);
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if ("POST".equals(method) && path.startsWith(CANCEL_PREFIX) && path.endsWith(CANCEL_SUFFIX)) {
                handleCancel(exchange, path.substring(CANCEL_PREFIX.length(), path.length() - CANCEL_SUFFIX.length()));
                return;
            }
            if ("GET".equals(method) && path.startsWith(LOOKUP_PREFIX)) {
                handleLookup(exchange, path.substring(LOOKUP_PREFIX.length()));
                return;
            }
            respond(exchange, 404, error("NOT_FOUND", "가짜 토스 서버가 모르는 경로: " + method + " " + path));
        }
    }

    private void handleCancel(HttpExchange exchange, String paymentKey) throws IOException {
        JsonNode body = readBody(exchange.getRequestBody());
        JsonNode refundable = body.get("refundableAmount");
        JsonNode reason = body.get("cancelReason");
        cancelRequests.add(new FakeTossCancelRequest(
            paymentKey,
            reason == null || reason.isNull() ? null : reason.asText(),
            refundable == null || refundable.isNull() ? null : refundable.asInt(),
            Instant.now()
        ));
        if (holdNextCancel.compareAndSet(true, false)) {
            CountDownLatch release = cancelRelease;
            cancelEntered.countDown();
            awaitQuietly(release);
        }
        respond(exchange, 200, payment(paymentKey, orderIdByPaymentKey.get(paymentKey)));
    }

    private void handleLookup(HttpExchange exchange, String pgOrderId) throws IOException {
        lookupCount.incrementAndGet();
        String paymentKey = orderIdByPaymentKey.entrySet().stream()
            .filter(entry -> entry.getValue().equals(pgOrderId))
            .map(Map.Entry::getKey)
            .findFirst()
            .orElse(null);
        if (paymentKey == null) {
            respond(exchange, 404, error("NOT_FOUND_PAYMENT", "존재하지 않는 결제 정보 입니다."));
            return;
        }
        respond(exchange, 200, payment(paymentKey, pgOrderId));
    }

    private Map<String, Object> payment(String paymentKey, String pgOrderId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("paymentKey", paymentKey);
        body.put("orderId", pgOrderId);
        body.put("status", "CANCELED");
        body.put("totalAmount", amountByPaymentKey.getOrDefault(paymentKey, 0));
        body.put("balanceAmount", 0);
        return body;
    }

    private static Map<String, Object> error(String code, String message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        return body;
    }

    private JsonNode readBody(InputStream input) throws IOException {
        byte[] bytes = input.readAllBytes();
        if (bytes.length == 0) {
            return objectMapper.createObjectNode();
        }
        return objectMapper.readTree(bytes);
    }

    private void respond(HttpExchange exchange, int status, Map<String, Object> body) throws IOException {
        byte[] bytes = objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(bytes);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(MAX_HOLD.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
