package com.pocketwise.auth.controller;

import com.pocketwise.auth.dto.AuthResponse;
import com.pocketwise.auth.dto.ForgotPasswordRequest;
import com.pocketwise.auth.dto.LoginRequest;
import com.pocketwise.auth.dto.RefreshRequest;
import com.pocketwise.auth.dto.RegisterRequest;
import com.pocketwise.auth.dto.ResetPasswordRequest;
import com.pocketwise.auth.dto.TokenRequest;
import com.pocketwise.auth.service.AuthService;
import com.pocketwise.auth.service.SessionService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.web.ClientInfo;
import com.pocketwise.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
public class AuthController {

    private final AuthService authService;
    private final SessionService sessionService;
    private final SessionResponses responses;
    private final RefreshCookies cookies;

    public AuthController(AuthService authService, SessionService sessionService, SessionResponses responses,
            RefreshCookies cookies) {
        this.authService = authService;
        this.sessionService = sessionService;
        this.responses = responses;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    @Operation(summary = "Create an account and start a session")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest body, HttpServletRequest request) {
        return responses.respond(HttpStatus.CREATED,
                authService.register(body, ClientInfo.userAgent(request), ClientInfo.ip(request)), request);
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in with email and password")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return responses.respond(HttpStatus.OK,
                authService.login(body.email(), body.password(), ClientInfo.userAgent(request), ClientInfo.ip(request)),
                request);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate the refresh token and get a new access token")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody(required = false) RefreshRequest body,
            HttpServletRequest request) {
        String token = cookies.resolve(request, body == null ? null : body.refreshToken());
        try {
            return responses.respond(HttpStatus.OK,
                    sessionService.rotate(token, ClientInfo.userAgent(request), ClientInfo.ip(request)), request);
        } catch (ApiException e) {
            if (e.code() == ErrorCode.SESSION_EXPIRED && !ClientInfo.isMobile(request)) {
                throw new ClearingCookieException(e, cookies.clear().toString());
            }
            throw e;
        }
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the current refresh token")
    public ResponseEntity<Void> logout(@Valid @RequestBody(required = false) RefreshRequest body, HttpServletRequest request) {
        authService.logout(cookies.resolve(request, body == null ? null : body.refreshToken()), ClientInfo.ip(request));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }

    @PostMapping("/verify-email")
    @Operation(summary = "Confirm an email address using the emailed token")
    public ResponseEntity<Void> verifyEmail(@Valid @RequestBody TokenRequest body, HttpServletRequest request) {
        authService.verifyEmail(body.token(), ClientInfo.ip(request));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resend-verification")
    @Operation(summary = "Send a new verification email to the signed-in user")
    public ResponseEntity<Void> resendVerification() {
        authService.resendVerification(CurrentUser.id());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Request a password reset email (always returns 202)")
    public ResponseEntity<Void> forgotPassword(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
        authService.forgotPassword(body.email(), ClientInfo.ip(request));
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Set a new password using the emailed token; signs out all sessions")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest body, HttpServletRequest request) {
        authService.resetPassword(body.token(), body.newPassword(), ClientInfo.ip(request));
        return ResponseEntity.noContent().build();
    }
}
