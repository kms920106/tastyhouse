package com.tastyhouse.adminapi.integration.bug;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;

import com.tastyhouse.adminapi.integration.support.IntegrationTestSupport;
import com.tastyhouse.adminapi.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

class BugReportAssignResolveRaceIntegrationTest extends IntegrationTestSupport {

    private static final String ASSIGNEE_PATH = "/api/bug-reports/v1/{id}/assignee";
    private static final String RESOLVED_ANSWER = "결제 모듈을 수정해 해결했습니다.";
    private static final long TIMEOUT_SECONDS = 20;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    private long bugReportId;
    private long assigneeAdminId;
    private String bearer;

    @BeforeEach
    void seedBugReport() {
        long memberId = fixtures.insertMember("bug-race-member");
        bugReportId = fixtures.insertInProgressBugReport(memberId, "결제 버튼이 눌리지 않음");
        assigneeAdminId = fixtures.seedAccountId();
        bearer = tokens.bearer(tokens.superAdmin(assigneeAdminId));
    }

    @Test
    @DisplayName("B1 처리 완료 대역(신고 FOR UPDATE → RESOLVED·답변 기록)이 미커밋인 사이 담당자 지정이 신고 잠금을 기다렸다가(LOCK WAIT 관측) 대역 커밋 뒤 200이고, 담당자는 지정되되 완료 상태와 답변이 유지된다")
    void assignWaitingOnResolveKeepsResolution() throws Exception {
        MockHttpServletResponse response = assignWhileResolveHoldsBugReport(true);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = bugReportRow();
        assertThat(row.get("status")).isEqualTo("RESOLVED");
        assertThat(row.get("admin_answer")).isEqualTo(RESOLVED_ANSWER);
        assertThat(row.get("resolved_at")).isNotNull();
        assertThat(((Number) row.get("assignee_admin_id")).longValue()).isEqualTo(assigneeAdminId);
    }

    @Test
    @DisplayName("B2 대조: 처리 완료 대역이 롤백하면 잠금 대기 뒤 담당자 지정은 200이고, 담당자는 지정되며 상태는 IN_PROGRESS, 답변은 비어 있다")
    void assignWaitingOnRolledBackResolveKeepsInProgress() throws Exception {
        MockHttpServletResponse response = assignWhileResolveHoldsBugReport(false);

        assertThat(response.getStatus()).isEqualTo(200);
        Map<String, Object> row = bugReportRow();
        assertThat(row.get("status")).isEqualTo("IN_PROGRESS");
        assertThat(row.get("admin_answer")).isNull();
        assertThat(row.get("resolved_at")).isNull();
        assertThat(((Number) row.get("assignee_admin_id")).longValue()).isEqualTo(assigneeAdminId);
    }

    private MockHttpServletResponse assignWhileResolveHoldsBugReport(boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection resolver = openAppUserConnection();
        Future<MockHttpServletResponse> pending = null;
        boolean finished = false;
        try {
            resolver.setAutoCommit(false);
            lockBugReportAndResolve(resolver);

            pending = executor.submit(this::assign);
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                resolver.commit();
            } else {
                resolver.rollback();
            }
            finished = true;

            return pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(resolver);
            }
            resolver.close();
            awaitQuietly(pending);
            executor.shutdownNow();
        }
    }

    private MockHttpServletResponse assign() throws Exception {
        String body = "{\"assigneeAdminId\":" + assigneeAdminId + "}";
        return mockMvc.perform(patch(ASSIGNEE_PATH, bugReportId)
                .header(HttpHeaders.AUTHORIZATION, bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn()
            .getResponse();
    }

    private void lockBugReportAndResolve(Connection connection) throws SQLException {
        try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM BUG_REPORT WHERE id = ? FOR UPDATE");
             PreparedStatement update = connection.prepareStatement(
                 "UPDATE BUG_REPORT SET status = 'RESOLVED', admin_answer = ?, resolved_at = NOW() WHERE id = ?")) {
            lock.setLong(1, bugReportId);
            lock.executeQuery().close();
            update.setString(1, RESOLVED_ANSWER);
            update.setLong(2, bugReportId);
            assertThat(update.executeUpdate()).isEqualTo(1);
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitQuietly(Future<?> pending) {
        if (pending == null) {
            return;
        }
        try {
            pending.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }

    private Map<String, Object> bugReportRow() {
        return jdbc.queryForMap(
            "SELECT status, admin_answer, resolved_at, assignee_admin_id FROM BUG_REPORT WHERE id = ?", bugReportId);
    }
}
