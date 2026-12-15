package com.tastyhouse.logging;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class ApiLoggingFilterTest {

    private static final String RESPONSE_JSON = "{\"accessToken\":\"tok-raw\"}";

    private final ApiLoggingFilter filter = new ApiLoggingFilter(new SensitiveFieldMasker(new ObjectMapper()));
    private final Logger logger = (Logger) LoggerFactory.getLogger(ApiLoggingFilter.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();
    private Level originalLevel;

    @BeforeEach
    void setUp() {
        originalLevel = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
        appender.stop();
        logger.setLevel(originalLevel);
    }

    @Test
    @DisplayName("JSON 요청·응답 본문은 민감 필드를 마스킹해 기록한다")
    void masksJsonBodies() throws Exception {
        MockHttpServletRequest request = jsonRequest("{\"email\":\"a@b.c\",\"password\":\"pw-raw\"}");

        filter.doFilter(request, new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));

        String logs = String.join("\n", logLines());
        assertThat(logs).doesNotContain("pw-raw", "tok-raw", "a@b.c");
        assertThat(logs).contains("[REQUEST BODY]", "[RESPONSE BODY]", "\"password\":\"***\"", "\"accessToken\":\"***\"");
    }

    @Test
    @DisplayName("multipart 요청 본문은 필터 체인이 InputStream을 읽지 않아도 Content-Length로 생략 표시를 기록한다")
    void omitsMultipartBody() throws Exception {
        byte[] body = "--x\r\nbinary-payload-raw\r\n--x--".getBytes(StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/upload");
        request.setContentType("multipart/form-data; boundary=x");
        request.setContent(body);

        filter.doFilter(request, new MockHttpServletResponse(), nonConsumingChain(RESPONSE_JSON));

        List<String> lines = logLines();
        assertThat(lines).contains("[REQUEST BODY] <omitted: multipart/form-data; boundary=x, " + body.length + " bytes>");
        assertThat(String.join("\n", lines)).doesNotContain("binary-payload-raw");
    }

    @Test
    @DisplayName("본문이 없는 요청은 Content-Type과 무관하게 요청 본문 라인을 기록하지 않는다")
    void skipsEmptyRequestBody() throws Exception {
        MockHttpServletRequest get = new MockHttpServletRequest("GET", "/api/shops");
        MockHttpServletRequest emptyJson = new MockHttpServletRequest("POST", "/api/auth/logout");
        emptyJson.setContentType("application/json");

        filter.doFilter(get, new MockHttpServletResponse(), nonConsumingChain(RESPONSE_JSON));
        filter.doFilter(emptyJson, new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));

        assertThat(logLines()).noneMatch(line -> line.startsWith("[REQUEST BODY]"));
    }

    @Test
    @DisplayName("64KB를 넘는 JSON 본문은 파싱하지 않고 생략 표시를 기록한다")
    void omitsOversizedJsonBody() throws Exception {
        char[] filler = new char[70 * 1024];
        Arrays.fill(filler, 'x');
        MockHttpServletRequest request = jsonRequest("{\"memo\":\"" + new String(filler) + "\"}");

        filter.doFilter(request, new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));

        assertThat(logLines()).anyMatch(line -> line.startsWith("[REQUEST BODY] <omitted: application/json"));
        assertThat(String.join("\n", logLines())).doesNotContain("xxxxxxxxxx");
    }

    @Test
    @DisplayName("2048자를 넘는 JSON 본문은 마스킹한 뒤에 잘라서 기록한다")
    void masksBeforeTruncating() throws Exception {
        char[] filler = new char[3000];
        Arrays.fill(filler, 'x');
        MockHttpServletRequest request = jsonRequest("{\"password\":\"pw-raw\",\"memo\":\"" + new String(filler) + "\"}");

        filter.doFilter(request, new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));

        String requestBodyLine = logLines().stream()
            .filter(line -> line.startsWith("[REQUEST BODY]"))
            .findFirst()
            .orElseThrow();
        assertThat(requestBodyLine).startsWith("[REQUEST BODY] {\"password\":\"***\"");
        assertThat(requestBodyLine).endsWith("... [truncated]");
        assertThat(requestBodyLine).doesNotContain("pw-raw", "[마스킹 실패");
    }

    @Test
    @DisplayName("와일드카드·누락 Content-Type 본문은 JSON으로 보지 않고 생략 표시를 기록한다")
    void omitsWildcardAndMissingContentType() throws Exception {
        MockHttpServletRequest wildcard = new MockHttpServletRequest("POST", "/api/upload");
        wildcard.setContentType("*/*");
        wildcard.setContent("raw-wildcard-body".getBytes(StandardCharsets.UTF_8));
        MockHttpServletRequest missing = new MockHttpServletRequest("POST", "/api/upload");
        missing.setContent("raw-missing-body".getBytes(StandardCharsets.UTF_8));

        filter.doFilter(wildcard, new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));
        filter.doFilter(missing, new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));

        List<String> lines = logLines();
        assertThat(lines).anyMatch(line -> line.startsWith("[REQUEST BODY] <omitted: */*"));
        assertThat(lines).anyMatch(line -> line.startsWith("[REQUEST BODY] <omitted: null"));
        assertThat(String.join("\n", lines)).doesNotContain("raw-wildcard-body", "raw-missing-body");
    }

    @Test
    @DisplayName("JSON Content-Type인데 본문이 깨졌으면 원문 대신 마스킹 실패 문구를 기록한다")
    void hidesMalformedJsonBody() throws Exception {
        filter.doFilter(jsonRequest("{\"password\":secret123"), new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));

        assertThat(logLines()).anyMatch(line -> line.equals("[REQUEST BODY] [마스킹 실패: 본문 생략]"));
        assertThat(String.join("\n", logLines())).doesNotContain("secret123");
    }

    @Test
    @DisplayName("마스킹은 로그에만 적용되고 클라이언트 응답 본문은 원문 그대로 전달된다")
    void deliversOriginalResponseBody() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(jsonRequest("{\"password\":\"pw-raw\"}"), response, consumingChain(RESPONSE_JSON));

        assertThat(response.getContentAsString()).isEqualTo(RESPONSE_JSON);
    }

    @Test
    @DisplayName("INFO 레벨에서는 본문을 기록하지 않고 메타 정보만 기록한다")
    void skipsBodiesAtInfoLevel() throws Exception {
        logger.setLevel(Level.INFO);

        filter.doFilter(jsonRequest("{\"password\":\"pw-raw\"}"), new MockHttpServletResponse(), consumingChain(RESPONSE_JSON));

        List<String> lines = logLines();
        assertThat(lines).noneMatch(line -> line.startsWith("[REQUEST BODY]") || line.startsWith("[RESPONSE BODY]"));
        assertThat(lines).anyMatch(line -> line.startsWith("[REQUEST]"));
        assertThat(lines).anyMatch(line -> line.startsWith("[RESPONSE]"));
    }

    @Test
    @DisplayName("위조된 X-Forwarded-For가 있어도 요청 로그의 IP는 remoteAddr이다")
    void requestLogUsesRemoteAddrInsteadOfForwardedHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/shops");
        request.setRemoteAddr("10.0.0.5");
        request.addHeader("X-Forwarded-For", "6.6.6.6");

        filter.doFilter(request, new MockHttpServletResponse(), nonConsumingChain(RESPONSE_JSON));

        assertThat(logLines()).contains("[REQUEST] GET /api/shops | IP: 10.0.0.5");
        assertThat(String.join("\n", logLines())).doesNotContain("6.6.6.6");
    }

    private MockHttpServletRequest jsonRequest(String body) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }

    private FilterChain consumingChain(String responseBody) {
        return (req, resp) -> {
            req.getInputStream().readAllBytes();
            resp.setContentType("application/json");
            resp.getOutputStream().write(responseBody.getBytes(StandardCharsets.UTF_8));
        };
    }

    private FilterChain nonConsumingChain(String responseBody) {
        return (req, resp) -> {
            resp.setContentType("application/json");
            resp.getOutputStream().write(responseBody.getBytes(StandardCharsets.UTF_8));
        };
    }

    private List<String> logLines() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }
}
