package com.tastyhouse.batch.integration.member;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tastyhouse.application.member.referral.port.in.RetryReferralRewardsUseCase;
import com.tastyhouse.batch.integration.support.IntegrationTestSupport;
import com.tastyhouse.batch.integration.support.LockWaits;

import static org.assertj.core.api.Assertions.assertThat;

class ReferralRewardRetryIntegrationTest extends IntegrationTestSupport {

    private static final int REWARD_POINT = 1000;
    private static final String REFERRER_REASON = "추천인 보상";
    private static final String REFEREE_REASON = "추천받기 보상";
    private static final long JOB_TIMEOUT_SECONDS = 10;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);

    @Autowired
    private RetryReferralRewardsUseCase retryReferralRewardsUseCase;

    private long referrerId;
    private long refereeId;

    @BeforeEach
    void seedMembers() {
        referrerId = fixtures.insertMember("referral-retry-referrer");
        refereeId = fixtures.insertMember("referral-retry-referee");
    }

    @Test
    @DisplayName("B1 리스너 실패로 6분째 PENDING에 고착된 추천 관계를 재처리하면 REWARDED가 되고 추천인·피추천인에게 1,000P씩 적립 이력 2행이 남는다")
    void stuckPendingReferralIsRewarded() {
        long referralId = fixtures.insertMemberReferral(referrerId, refereeId, "PENDING", LocalDateTime.now().minusMinutes(6));

        retryReferralRewardsUseCase.retryReferralRewards();

        assertRewarded(referralId);
    }

    @Test
    @DisplayName("B2 생성 4분째인 PENDING 추천 관계는 정상 리스너가 처리 중일 수 있으므로 재처리 대상이 아니다")
    void recentPendingReferralIsUntouched() {
        long referralId = fixtures.insertMemberReferral(referrerId, refereeId, "PENDING", LocalDateTime.now().minusMinutes(4));

        retryReferralRewardsUseCase.retryReferralRewards();

        assertThat(referralStatus(referralId)).isEqualTo("PENDING");
        assertThat(historyCount()).isZero();
    }

    @Test
    @DisplayName("B3 이미 REWARDED인 추천 관계는 재처리가 다시 적립하지 않는다")
    void rewardedReferralIsNotPaidAgain() {
        long referralId = fixtures.insertMemberReferral(referrerId, refereeId, "REWARDED", LocalDateTime.now().minusMinutes(6));

        retryReferralRewardsUseCase.retryReferralRewards();

        assertThat(referralStatus(referralId)).isEqualTo("REWARDED");
        assertThat(historyCount()).isZero();
    }

    @Test
    @DisplayName("B4 다른 트랜잭션이 추천 행을 잠근 채 REWARDED로 바꾸고 커밋하면, 재처리는 잠금을 기다렸다가 보상 대기가 아님을 보고 적립하지 않는다")
    void retryYieldsToConcurrentReward() throws Exception {
        long referralId = fixtures.insertMemberReferral(referrerId, refereeId, "PENDING", LocalDateTime.now().minusMinutes(6));

        runRetryWhileLocked(referralId, true);

        assertThat(referralStatus(referralId)).isEqualTo("REWARDED");
        assertThat(historyCount())
            .as("잠금 뒤 상태를 다시 보지 않으면 이미 지급된 보상을 한 번 더 적립한다")
            .isZero();
    }

    @Test
    @DisplayName("B5 다른 트랜잭션이 추천 행을 잠갔다가 롤백하면, 재처리는 잠금을 얻은 뒤 보상 대기를 확인하고 양쪽에 1,000P씩 적립한다")
    void retryRewardsAfterConcurrentRollback() throws Exception {
        long referralId = fixtures.insertMemberReferral(referrerId, refereeId, "PENDING", LocalDateTime.now().minusMinutes(6));

        runRetryWhileLocked(referralId, false);

        assertRewarded(referralId);
    }

    private void runRetryWhileLocked(long referralId, boolean commit) throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection other = openAppUserConnection();
        Future<?> job = null;
        boolean finished = false;
        try {
            other.setAutoCommit(false);
            execute(other, "SELECT id FROM MEMBER_REFERRAL WHERE id = ? FOR UPDATE", referralId);
            execute(other, "UPDATE MEMBER_REFERRAL SET status = 'REWARDED' WHERE id = ?", referralId);

            job = executor.submit(() -> retryReferralRewardsUseCase.retryReferralRewards());
            try (Connection root = openRootConnection()) {
                LockWaits.awaitLockWait(root, LOCK_WAIT_TIMEOUT);
            }
            if (commit) {
                other.commit();
            } else {
                other.rollback();
            }
            finished = true;

            job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } finally {
            if (!finished) {
                rollbackQuietly(other);
            }
            other.close();
            awaitQuietly(job);
            executor.shutdownNow();
        }
    }

    private void assertRewarded(long referralId) {
        assertThat(referralStatus(referralId)).isEqualTo("REWARDED");
        assertThat(pointBalance(referrerId)).isEqualTo(REWARD_POINT);
        assertThat(pointBalance(refereeId)).isEqualTo(REWARD_POINT);
        assertThat(reasons()).containsExactlyInAnyOrder(REFERRER_REASON, REFEREE_REASON);
    }

    private String referralStatus(long referralId) {
        return jdbc.queryForObject("SELECT status FROM MEMBER_REFERRAL WHERE id = ?", String.class, referralId);
    }

    private int pointBalance(long memberId) {
        return jdbc.queryForObject("SELECT available_points FROM POINT WHERE member_id = ?", Integer.class, memberId);
    }

    private int historyCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM POINT_HISTORY", Integer.class);
    }

    private List<String> reasons() {
        return jdbc.queryForList("SELECT reason FROM POINT_HISTORY", String.class);
    }

    private static void execute(Connection connection, String sql, long id) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            statement.execute();
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
        }
    }

    private static void awaitQuietly(Future<?> job) {
        if (job == null) {
            return;
        }
        try {
            job.get(JOB_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
    }
}
