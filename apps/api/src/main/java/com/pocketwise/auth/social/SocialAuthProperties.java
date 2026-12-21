package com.pocketwise.auth.social;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sign in with Google / Apple. A provider is off until at least one client ID is configured. Client IDs are public
 * identifiers (they appear in the web page and the app), not secrets. Signing in needs no client secret: the app
 * sends the provider's signed ID token and the API checks its signature against the provider's published keys.
 */
@ConfigurationProperties("pocketwise.social-auth")
public record SocialAuthProperties(Provider google, Provider apple) {

    public SocialAuthProperties {
        google = withDefaults(google, "https://www.googleapis.com/oauth2/v3/certs",
                List.of("https://accounts.google.com", "accounts.google.com"));
        apple = withDefaults(apple, "https://appleid.apple.com/auth/keys", List.of("https://appleid.apple.com"));
    }

    public Provider get(SocialProvider provider) {
        return provider == SocialProvider.GOOGLE ? google : apple;
    }

    private static Provider withDefaults(Provider p, String jwksUri, List<String> issuers) {
        if (p == null) {
            return new Provider(List.of(), jwksUri, issuers);
        }
        return new Provider(
                p.clientIds() == null ? List.of() : p.clientIds().stream().filter(s -> s != null && !s.isBlank()).map(String::strip).toList(),
                p.jwksUri() == null || p.jwksUri().isBlank() ? jwksUri : p.jwksUri(),
                p.issuers() == null || p.issuers().isEmpty() ? issuers : p.issuers());
    }

    /**
     * {@code clientIds}: every audience we accept (e.g. the web client ID and the iOS/Android ones for Google; the
     * Services ID and the app's bundle ID for Apple). The first one is what the web page uses.
     */
    public record Provider(List<String> clientIds, String jwksUri, List<String> issuers) {
        public boolean enabled() {
            return !clientIds.isEmpty();
        }

        public String webClientId() {
            return clientIds.isEmpty() ? null : clientIds.getFirst();
        }
    }
}
