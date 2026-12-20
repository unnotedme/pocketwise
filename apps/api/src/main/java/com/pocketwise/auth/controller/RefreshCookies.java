package com.pocketwise.auth.controller;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.config.PocketwiseProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Web refresh-token cookie: HttpOnly (no JS access), SameSite=Lax, path-scoped to the auth endpoints.
 * Cookie-authenticated calls must also send {@code X-Pocketwise-Client}; a custom header cannot be
 * attached to a cross-site form post, which closes the CSRF gap on refresh/logout.
 */
@Component
public class RefreshCookies {

    public static final String NAME = "pw_refresh";
    public static final String CLIENT_HEADER = "X-Pocketwise-Client";
    private static final String PATH = "/api/v1/auth";

    private final PocketwiseProperties properties;

    public RefreshCookies(PocketwiseProperties properties) {
        this.properties = properties;
    }

    public ResponseCookie create(String rawToken) {
        return base(rawToken).maxAge(properties.jwt().refreshTokenTtl()).build();
    }

    public ResponseCookie clear() {
        return base("").maxAge(Duration.ZERO).build();
    }

    /** Returns the token from the body (mobile) or the cookie (web, CSRF-guarded). */
    public String resolve(HttpServletRequest request, String bodyToken) {
        if (bodyToken != null && !bodyToken.isBlank()) {
            return bodyToken;
        }
        String fromCookie = readCookie(request);
        if (fromCookie != null && request.getHeader(CLIENT_HEADER) == null) {
            throw new ApiException(ErrorCode.FORBIDDEN, "Missing client header");
        }
        return fromCookie;
    }

    private String readCookie(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie c : request.getCookies()) {
            if (NAME.equals(c.getName()) && !c.getValue().isBlank()) {
                return c.getValue();
            }
        }
        return null;
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite("Lax")
                .path(PATH);
    }
}
