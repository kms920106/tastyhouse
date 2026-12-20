package com.tastyhouse.crossapp.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

record CrossAppEnvironment(
    MySQLContainer<?> mysql,
    GenericContainer<?> redis,
    FakeTossServer fakeToss,
    AppProcess web,
    AppProcess admin,
    CrossAppFixtures fixtures,
    ApiClient api,
    long memberId,
    long shopId
) {

    private static final String MEMBER_USERNAME = "crossapp-member";
    private static final String MEMBER_PASSWORD = "crossapp-member-password";
    private static final String ADMIN_USERNAME = "crossapp-admin";
    private static final String ADMIN_PASSWORD = "crossapp-seed-password";
    private static final String WEB_STARTED = "Started WebApiApplication";
    private static final String ADMIN_STARTED = "Started AdminApiApplication";
    private static final String ADMIN_SEEDED = "[AdminSeeder]";
    private static final Duration BOOT_TIMEOUT = Duration.ofSeconds(120);
    private static final Duration SEED_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration LOGIN_RETRY_TIMEOUT = Duration.ofSeconds(10);

    static CrossAppEnvironment boot() {
        Deque<Runnable> cleanup = new ArrayDeque<>();
        Thread shutdownHook = new Thread(() -> runAll(cleanup));
        Runtime.getRuntime().addShutdownHook(shutdownHook);
        try {
            return start(cleanup);
        } catch (RuntimeException e) {
            runAll(cleanup);
            Runtime.getRuntime().removeShutdownHook(shutdownHook);
            throw e;
        }
    }

    private static CrossAppEnvironment start(Deque<Runnable> cleanup) {
        MySQLContainer<?> mysql = new MySQLContainer<>(DockerImageName.parse("mysql:8.0"));
        GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7")).withExposedPorts(6379);
        cleanup.push(mysql::stop);
        cleanup.push(redis::stop);
        mysql.start();
        redis.start();

        DriverManagerDataSource dataSource =
            new DriverManagerDataSource(mysql.getJdbcUrl(), mysql.getUsername(), mysql.getPassword());
        applySchema(dataSource);
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        CrossAppFixtures fixtures = new CrossAppFixtures(jdbc);
        fixtures.cleanUp();
        long memberId = fixtures.insertMember(MEMBER_USERNAME, new BCryptPasswordEncoder().encode(MEMBER_PASSWORD));
        long shopId = fixtures.insertShop("교차 앱 통합 테스트 가게");

        FakeTossServer fakeToss = FakeTossServer.start();
        cleanup.push(fakeToss::stop);
        Path workDir = Path.of(requiredProperty("tastyhouse.workDir"));
        Path secretsDir = writeFakeFirebaseServiceAccount(workDir.resolve("secrets"));
        Map<String, String> common = commonEnvironment(mysql, redis, secretsDir);
        List<String> arguments = List.of(
            "--pg.tosspayments.base-url=" + fakeToss.baseUrl(),
            "--file.provider=firebase"
        );

        AppProcess web = AppProcess.start(
            "web", Path.of(requiredProperty("tastyhouse.webApiJar")), workDir.resolve("web"),
            merge(common, webEnvironment()), arguments
        );
        cleanup.push(web::stop);
        AppProcess admin = AppProcess.start(
            "admin", Path.of(requiredProperty("tastyhouse.adminApiJar")), workDir.resolve("admin"),
            merge(common, adminEnvironment()), arguments
        );
        cleanup.push(admin::stop);
        CompletableFuture<Void> webReady = CompletableFuture.runAsync(() -> web.awaitLog(WEB_STARTED, BOOT_TIMEOUT));
        CompletableFuture<Void> adminReady = CompletableFuture.runAsync(() -> {
            admin.awaitLog(ADMIN_STARTED, BOOT_TIMEOUT);
            admin.awaitLog(ADMIN_SEEDED, SEED_TIMEOUT);
        });
        CompletableFuture.allOf(webReady, adminReady).join();

        ApiClient api = new ApiClient(web.baseUrl(), admin.baseUrl());
        ApiResult memberLogin = api.memberLogin(MEMBER_USERNAME, MEMBER_PASSWORD);
        if (!memberLogin.isOk()) {
            throw new IllegalStateException("회원 로그인 실패: " + memberLogin + "\n" + web.tail());
        }
        loginAdminWithRetry(api, admin);
        return new CrossAppEnvironment(mysql, redis, fakeToss, web, admin, fixtures, api, memberId, shopId);
    }

    private static void runAll(Deque<Runnable> cleanup) {
        while (!cleanup.isEmpty()) {
            try {
                cleanup.pop().run();
            } catch (RuntimeException ignored) {
                continue;
            }
        }
    }

    void assertAppsAlive() {
        web.assertAlive();
        admin.assertAlive();
    }

    private static void loginAdminWithRetry(ApiClient api, AppProcess admin) {
        long deadline = System.nanoTime() + LOGIN_RETRY_TIMEOUT.toNanos();
        ApiResult result = api.adminLogin(ADMIN_USERNAME, ADMIN_PASSWORD);
        while (result.status() == 401 && System.nanoTime() < deadline) {
            admin.assertAlive();
            sleepOneSecond();
            result = api.adminLogin(ADMIN_USERNAME, ADMIN_PASSWORD);
        }
        if (!result.isOk()) {
            throw new IllegalStateException("관리자 로그인 실패: " + result + "\n" + admin.tail());
        }
    }

    private static void applySchema(DriverManagerDataSource dataSource) {
        Path schema = Path.of(requiredProperty("tastyhouse.schema"));
        try (Connection connection = dataSource.getConnection()) {
            ScriptUtils.executeSqlScript(
                connection, new EncodedResource(new FileSystemResource(schema), StandardCharsets.UTF_8));
        } catch (SQLException e) {
            throw new IllegalStateException("schema.sql 적용 실패", e);
        }
    }

    private static Map<String, String> commonEnvironment(
        MySQLContainer<?> mysql, GenericContainer<?> redis, Path secretsDir
    ) {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("DB_URL", mysql.getJdbcUrl());
        env.put("DB_USERNAME", mysql.getUsername());
        env.put("DB_PASSWORD", mysql.getPassword());
        env.put("REDIS_HOST", redis.getHost());
        env.put("REDIS_PORT", String.valueOf(redis.getMappedPort(6379)));
        env.put("TOSS_SECRET_KEY", "test_sk_crossapp");
        env.put("FIREBASE_STORAGE_BUCKET", "crossapp-bucket");
        env.put("SECRETS_DIR", secretsDir.toString());
        return env;
    }

    private static Map<String, String> webEnvironment() {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("JWT_SECRET_WEB",
            "aW50ZWdyYXRpb24tdGVzdC1vbmx5LWp3dC1zZWNyZXQtd2ViLTAxMjM0NTY3ODlhYmNkZWZnaGlqa2xtbm9wcQ==");
        env.put("MAIL_SENDER_ADDRESS", "crossapp@example.com");
        env.put("SMS_SENDER_NUMBER", "01000000000");
        env.put("GMAIL_USERNAME", "crossapp@example.com");
        env.put("GMAIL_APP_PASSWORD", "crossapp");
        env.put("SOLAPI_API_KEY", "crossapp");
        env.put("SOLAPI_API_SECRET", "crossapp");
        env.put("KAKAO_CLIENT_ID", "crossapp");
        env.put("KAKAO_REDIRECT_URI", "http://localhost/crossapp/kakao");
        env.put("NAVER_CLIENT_ID", "crossapp");
        env.put("NAVER_CLIENT_SECRET", "crossapp");
        env.put("NAVER_REDIRECT_URI", "http://localhost/crossapp/naver");
        env.put("APPLE_TEAM_ID", "crossapp");
        env.put("APPLE_CLIENT_ID", "crossapp");
        env.put("APPLE_KEY_ID", "crossapp");
        env.put("APPLE_REDIRECT_URI", "http://localhost/crossapp/apple");
        env.put("APPLE_PRIVATE_KEY", "crossapp");
        env.put("FACEBOOK_APP_ID", "crossapp");
        env.put("FACEBOOK_APP_SECRET", "crossapp");
        return env;
    }

    private static Map<String, String> adminEnvironment() {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("JWT_SECRET_ADMIN",
            "aW50ZWdyYXRpb24tdGVzdC1vbmx5LWp3dC1zZWNyZXQtYWRtaW4teHh4eHh4eHh4eHh4eHh4eHh4eHh4eHh4eA==");
        env.put("ADMIN_SEED_USERNAME", ADMIN_USERNAME);
        env.put("ADMIN_SEED_PASSWORD", ADMIN_PASSWORD);
        return env;
    }

    private static Map<String, String> merge(Map<String, String> base, Map<String, String> extra) {
        Map<String, String> merged = new HashMap<>(base);
        merged.putAll(extra);
        return merged;
    }

    private static Path writeFakeFirebaseServiceAccount(Path secretsDir) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            String encoded = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                .encodeToString(keyPair.getPrivate().getEncoded());
            String pem = "-----BEGIN PRIVATE KEY-----\n" + encoded + "\n-----END PRIVATE KEY-----\n";
            Map<String, String> account = new LinkedHashMap<>();
            account.put("type", "service_account");
            account.put("project_id", "crossapp-test");
            account.put("private_key_id", "crossapp-test-key");
            account.put("private_key", pem);
            account.put("client_email", "crossapp@crossapp-test.iam.gserviceaccount.com");
            account.put("client_id", "000000000000000000000");
            account.put("token_uri", "http://localhost/crossapp/token");
            Path file = secretsDir.resolve("firebase").resolve("service-account");
            Files.createDirectories(file.getParent());
            Files.writeString(file, new ObjectMapper().writeValueAsString(account), StandardCharsets.UTF_8);
            return secretsDir;
        } catch (IOException e) {
            throw new UncheckedIOException("가짜 Firebase 서비스 계정 파일 생성 실패", e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("RSA 키 생성 실패", e);
        }
    }

    private static String requiredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                "시스템 속성 " + name + "이 없다. backend에서 ./gradlew :cross-app-integration-test:integrationTest로 실행한다");
        }
        return value;
    }

    private static void sleepOneSecond() {
        try {
            Thread.sleep(1_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("관리자 로그인 재시도 중 인터럽트", e);
        }
    }
}
