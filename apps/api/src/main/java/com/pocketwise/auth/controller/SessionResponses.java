package com.pocketwise.auth.controller;

import com.pocketwise.auth.dto.AuthResponse;
import com.pocketwise.auth.service.Session;
import com.pocketwise.common.web.ClientInfo;
import com.pocketwise.user.dto.UserResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/** Shapes a {@link Session} for the calling client type (cookie for web, body for mobile). */
@Component
public class SessionResponses {

    private final RefreshCookies cookies;

    public SessionResponses(RefreshCookies cookies) {
        this.cookies = cookies;
    }

    public ResponseEntity<AuthResponse> respond(HttpStatus status, Session session, HttpServletRequest request) {
        boolean mobile = ClientInfo.isMobile(request);
        AuthResponse body = new AuthResponse(session.accessToken(), "Bearer", session.expiresInSeconds(),
                mobile ? session.refreshToken() : null, UserResponse.from(session.user()));
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status).header(HttpHeaders.CACHE_CONTROL, "no-store");
        if (!mobile) {
            builder.header(HttpHeaders.SET_COOKIE, cookies.create(session.refreshToken()).toString());
        }
        return builder.body(body);
    }
}
