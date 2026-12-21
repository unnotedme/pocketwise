package com.pocketwise.auth.social;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * {@code idToken}: the provider's signed ID token. {@code nonce}: the raw nonce the client generated for this sign-in.
 * {@code acceptTerms}: required when this creates a new account. {@code displayName}: Apple shares the name with the
 * app only on the first sign-in, so the client passes it along.
 */
public record SocialSignInRequest(
        @NotBlank @Size(max = 8192) String idToken,
        @Size(max = 200) String nonce,
        Boolean acceptTerms,
        @Size(max = 100) String displayName,
        @Size(max = 64) String timezone,
        @Size(min = 3, max = 3) String currency) {}
