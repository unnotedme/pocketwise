package com.pocketwise.security;

import com.pocketwise.common.crypto.SecureTokens;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.error.ProblemDetails;
import com.pocketwise.common.web.ClientInfo;
import com.pocketwise.config.PocketwiseProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/** Per-IP, per-endpoint throttle for unauthenticated auth endpoints (credential stuffing, email bombing). */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private final RateLimiter rateLimiter;
    private final PocketwiseProperties properties;

    public AuthRateLimitFilter(RateLimiter rateLimiter, PocketwiseProperties properties) {
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("POST".equals(request.getMethod()) && request.getRequestURI().startsWith("/api/v1/auth/"));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String uri = request.getRequestURI();
        String key = "auth:" + uri + ":" + SecureTokens.sha256Hex(ClientInfo.ip(request));
        if (!rateLimiter.tryAcquire(key, limitFor(uri), Duration.ofMinutes(1))) {
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getWriter().write(ProblemDetails.json(ErrorCode.RATE_LIMITED, request.getRequestURI()));
            return;
        }
        chain.doFilter(request, response);
    }

    /**
     * Refresh/logout run on every page load and use 256-bit random tokens (not guessable), so they get a
     * much higher ceiling; credential and email-sending endpoints keep the strict limit.
     */
    private int limitFor(String uri) {
        int base = properties.rateLimit().authRequestsPerMinute();
        return uri.endsWith("/refresh") || uri.endsWith("/logout") ? base * 10 : base;
    }
}
