package com.tastyhouse.adminapi.integration.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Duration;

public final class LockWaits {

    private static final long POLL_MILLIS = 200;

    private LockWaits() {
    }

    public static void awaitLockWait(Connection root, Duration timeout) throws Exception {
        long deadline = System.currentTimeMillis() + timeout.toMillis();
        try (PreparedStatement statement = root.prepareStatement(
            "SELECT COUNT(*) FROM information_schema.INNODB_TRX WHERE trx_state = 'LOCK WAIT'"
        )) {
            while (System.currentTimeMillis() < deadline) {
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    if (resultSet.getInt(1) > 0) {
                        return;
                    }
                }
                Thread.sleep(POLL_MILLIS);
            }
        }
        throw new AssertionError(timeout.toMillis() + "ms 안에 INNODB_TRX의 LOCK WAIT 트랜잭션을 관측하지 못했다");
    }
}
