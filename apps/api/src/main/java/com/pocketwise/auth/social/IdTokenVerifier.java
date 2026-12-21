package com.pocketwise.auth.social;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/**
 * Checks a Google or Apple ID token: RS256 signature against the provider's published keys (fetched and cached by
 * Nimbus), issuer, audience (one of our client IDs), expiry, and the nonce when the client sent one. Nothing from an
 * unverified token is trusted. Tokens are never logged.
 */
@Component
public class IdTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(IdTokenVerifier.class);

    public record VerifiedIdentity(String subject, String email, boolean emailVerified, String name) {}

    private final SocialAuthProperties properties;
    private final Map<SocialProvider, JwtDecoder> decoders = new EnumMap<>(SocialProvider.class);

    public IdTokenVerifier(SocialAuthProperties properties) {
        this.properties = properties;
    }

    public VerifiedIdentity verify(SocialProvider provider, String idToken, String nonce) {
        SocialAuthProperties.Provider config = properties.get(provider);
        if (!config.enabled()) {
            throw ApiException.notFound();
        }
        Jwt jwt;
        try {
            jwt = decoder(provider, config).decode(idToken);
        } catch (JwtException e) {
            log.info("Rejected {} ID token: {}", provider, e.getClass().getSimpleName());
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "That sign-in didn't work. Please try again.");
        }
        String tokenNonce = jwt.getClaimAsString("nonce");
        if (tokenNonce != null && (nonce == null || !(tokenNonce.equals(nonce) || tokenNonce.equals(sha256Hex(nonce))))) {
            log.info("Rejected {} ID token: nonce mismatch", provider);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "That sign-in didn't work. Please try again.");
        }
        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, "That sign-in didn't work. Please try again.");
        }
        Object verified = jwt.getClaims().get("email_verified");
        boolean emailVerified = Boolean.TRUE.equals(verified) || "true".equals(verified);
        return new VerifiedIdentity(subject, jwt.getClaimAsString("email"), emailVerified, jwt.getClaimAsString("name"));
    }

    private synchronized JwtDecoder decoder(SocialProvider provider, SocialAuthProperties.Provider config) {
        return decoders.computeIfAbsent(provider, p -> {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(config.jwksUri()).jwsAlgorithm(SignatureAlgorithm.RS256).build();
            decoder.setJwtValidator(validator(config));
            return decoder;
        });
    }

    static OAuth2TokenValidator<Jwt> validator(SocialAuthProperties.Provider config) {
        OAuth2TokenValidator<Jwt> issuer = jwt -> config.issuers().contains(jwt.getClaimAsString("iss"))
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "issuer", null));
        OAuth2TokenValidator<Jwt> audience = jwt -> {
            List<String> aud = jwt.getAudience();
            return aud != null && aud.stream().anyMatch(config.clientIds()::contains)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "audience", null));
        };
        return new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), issuer, audience);
    }

    static String sha256Hex(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
