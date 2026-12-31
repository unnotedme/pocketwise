package com.pocketwise.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.pocketwise.config.PocketwiseProperties;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthRateLimitFilterTest {

    private final PocketwiseProperties properties = new PocketwiseProperties(
            new PocketwiseProperties.Jwt("x", "iss", Duration.ofMinutes(15), Duration.ofDays(30), Duration.ofSeconds(30)),
            "http://localhost:3000", List.of(), false, "salt",
            new PocketwiseProperties.Email("smtp", "a@b.c"),
            new PocketwiseProperties.RateLimit(3, 5, Duration.ofMinutes(15)));
    private final AuthRateLimitFilter filter = new AuthRateLimitFilter(new RateLimiter(Clock.systemUTC()), properties);

    private int post(String uri, String ip) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("POST", uri);
        req.setRemoteAddr(ip);
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        return res.getStatus();
    }

    @Test
    void throttlesLoginPerIpWithProblemResponse() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(post("/api/v1/auth/login", "10.0.0.1")).isEqualTo(200);
        }
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/v1/auth/login");
        req.setRemoteAddr("10.0.0.1");
        MockHttpServletResponse res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        assertThat(res.getStatus()).isEqualTo(429);
        assertThat(res.getHeader("Retry-After")).isEqualTo("60");
        assertThat(res.getContentAsString()).contains("\"code\":\"RATE_LIMITED\"");
        // Another client is unaffected.
        assertThat(post("/api/v1/auth/login", "10.0.0.2")).isEqualTo(200);
    }

    @Test
    void refreshHasAHigherCeilingBecauseItRunsOnEveryPageLoad() throws Exception {
        for (int i = 0; i < 30; i++) {
            assertThat(post("/api/v1/auth/refresh", "10.0.0.3")).isEqualTo(200);
        }
        assertThat(post("/api/v1/auth/refresh", "10.0.0.3")).isEqualTo(429);
    }

    @Test
    void ignoresNonAuthRequests() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(post("/api/v1/users/me", "10.0.0.4")).isEqualTo(200);
        }
    }
}
