package com.tastyhouse.apicommon.ratelimit;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.tastyhouse.security.ratelimit.RateLimitCounterPort;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitAspectTest {

    private final List<String> recordedKeys = new ArrayList<>();
    private final RateLimitCounterPort counter = (key, limit, window) -> {
        recordedKeys.add(key);
        return false;
    };

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("IP 키는 위조된 X-Forwarded-For가 아니라 remoteAddr로 만든다")
    void ipKeyUsesRemoteAddrInsteadOfForwardedHeader() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.5");
        request.addHeader("X-Forwarded-For", "6.6.6.6");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        proxiedTarget().limitedByIp();

        assertThat(recordedKeys).containsExactly("rate_limit:test:10.0.0.5");
    }

    @Test
    @DisplayName("요청 컨텍스트가 없으면 IP 키의 식별자는 unknown이다")
    void ipKeyFallsBackToUnknownWithoutRequestContext() {
        RequestContextHolder.resetRequestAttributes();

        proxiedTarget().limitedByIp();

        assertThat(recordedKeys).containsExactly("rate_limit:test:unknown");
    }

    private LimitedTarget proxiedTarget() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new LimitedTarget());
        factory.setProxyTargetClass(true);
        factory.addAspect(new RateLimitAspect(counter));
        return factory.getProxy();
    }

    static class LimitedTarget {

        @RateLimit(limit = 10, windowSeconds = 60, keyType = RateLimitKeyType.IP, keyPrefix = "rate_limit:test")
        public void limitedByIp() {
        }
    }
}
