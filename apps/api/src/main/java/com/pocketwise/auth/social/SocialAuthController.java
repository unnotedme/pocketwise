package com.pocketwise.auth.social;

import com.pocketwise.auth.controller.SessionResponses;
import com.pocketwise.auth.dto.AuthResponse;
import com.pocketwise.common.web.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SocialAuthController {

    public record ProviderInfo(boolean enabled, String clientId) {}

    public record ProvidersResponse(ProviderInfo google, ProviderInfo apple) {}

    private final SocialAuthProperties properties;
    private final SocialSignInService service;
    private final SessionResponses responses;

    public SocialAuthController(SocialAuthProperties properties, SocialSignInService service, SessionResponses responses) {
        this.properties = properties;
        this.service = service;
        this.responses = responses;
    }

    @GetMapping("/api/v1/auth/providers")
    @Operation(summary = "Which sign-in providers are configured, with the public client ID the web page needs")
    public ProvidersResponse providers() {
        return new ProvidersResponse(info(properties.google()), info(properties.apple()));
    }

    @PostMapping("/api/v1/auth/social/{provider}")
    @Operation(summary = "Sign in (or create an account) with a Google or Apple ID token")
    public ResponseEntity<AuthResponse> signIn(@PathVariable String provider, @Valid @RequestBody SocialSignInRequest body,
            HttpServletRequest request) {
        return responses.respond(HttpStatus.OK,
                service.signIn(SocialProvider.fromPath(provider), body, ClientInfo.userAgent(request), ClientInfo.ip(request)), request);
    }

    private static ProviderInfo info(SocialAuthProperties.Provider p) {
        return new ProviderInfo(p.enabled(), p.webClientId());
    }
}
