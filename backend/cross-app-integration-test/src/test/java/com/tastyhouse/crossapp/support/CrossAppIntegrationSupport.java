package com.tastyhouse.crossapp.support;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;

@Tag("integration")
public abstract class CrossAppIntegrationSupport {

    private static CrossAppEnvironment environment;
    private static RuntimeException bootFailure;

    protected CrossAppFixtures fixtures;
    protected FakeTossServer fakeToss;
    protected ApiClient api;
    protected AppProcess webApp;
    protected long memberId;
    protected long shopId;

    @BeforeEach
    protected void resetCrossAppState() {
        CrossAppEnvironment current = environment();
        fixtures = current.fixtures();
        fakeToss = current.fakeToss();
        api = current.api();
        webApp = current.web();
        memberId = current.memberId();
        shopId = current.shopId();
        current.assertAppsAlive();
        fixtures.cleanUp();
        fakeToss.reset();
    }

    private static synchronized CrossAppEnvironment environment() {
        if (bootFailure != null) {
            throw new IllegalStateException("교차 앱 환경 기동이 이미 실패했다. 첫 실패 원인을 본다", bootFailure);
        }
        if (environment == null) {
            try {
                environment = CrossAppEnvironment.boot();
            } catch (RuntimeException e) {
                bootFailure = e;
                throw e;
            }
        }
        return environment;
    }
}
