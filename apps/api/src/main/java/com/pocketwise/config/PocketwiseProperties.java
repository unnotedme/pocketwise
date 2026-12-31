package com.pocketwise.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.List;
import org.hibernate.validator.constraints.time.DurationMax;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Strongly typed application configuration. Startup fails fast when required values are missing. */
@Validated
@ConfigurationProperties(prefix = "pocketwise")
public record PocketwiseProperties(
        @Valid @NotNull Jwt jwt,
        @NotBlank String webBaseUrl,
        List<String> corsAllowedOrigins,
        boolean cookieSecure,
        @NotBlank(message = "POCKETWISE_AUDIT_IP_SALT must be set") String auditIpSalt,
        @Valid @NotNull Email email,
        @Valid @NotNull RateLimit rateLimit) {

    public record Jwt(
            @NotBlank(message = "POCKETWISE_JWT_SECRET must be set (base64, >= 32 bytes)") String secret,
            @NotBlank String issuer,
            @NotNull Duration accessTokenTtl,
            @NotNull Duration refreshTokenTtl,
            /** How long a just-rotated refresh token may be presented again; zero turns the tolerance off. */
            @NotNull @DurationMin @DurationMax(minutes = 5) Duration refreshRotationGrace) {}

    public record Email(@NotBlank String provider, @NotBlank String from) {}

    public record RateLimit(
            @Positive int authRequestsPerMinute,
            @Positive int loginFailuresPerWindow,
            @NotNull Duration loginFailureWindow) {}
}
