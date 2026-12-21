package com.pocketwise.auth.social;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.pocketwise.support.IntegrationTest;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Google and Apple sign-in against a local key server that plays the provider. No real provider is contacted. */
@IntegrationTest
class SocialSignInIntegrationTest {

    static final RSAKey KEY;
    static final RSAKey OTHER_KEY;
    static final HttpServer JWKS;

    static {
        try {
            KEY = new RSAKeyGenerator(2048).keyID("k1").generate();
            OTHER_KEY = new RSAKeyGenerator(2048).keyID("k1").generate();
            JWKS = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            byte[] body = new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);
            JWKS.createContext("/jwks", ex -> {
                ex.getResponseHeaders().add("Content-Type", "application/json");
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
                ex.close();
            });
            JWKS.start();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        String uri = "http://127.0.0.1:" + JWKS.getAddress().getPort() + "/jwks";
        r.add("pocketwise.social-auth.google.client-ids", () -> "web-client.apps.googleusercontent.com,ios-client");
        r.add("pocketwise.social-auth.google.jwks-uri", () -> uri);
        r.add("pocketwise.social-auth.apple.client-ids", () -> "com.pocketwise.web,com.pocketwise.app");
        r.add("pocketwise.social-auth.apple.jwks-uri", () -> uri);
    }

    @AfterAll
    static void stop() {
        JWKS.stop(0);
    }

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    static String token(RSAKey key, Map<String, Object> claims) throws Exception {
        var b = new JWTClaimsSet.Builder()
                .issuer("https://accounts.google.com").audience("web-client.apps.googleusercontent.com")
                .issueTime(new Date()).expirationTime(new Date(System.currentTimeMillis() + 300_000));
        claims.forEach(b::claim);
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").build(), b.build());
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }

    static String googleToken(String sub, String email) throws Exception {
        return token(KEY, Map.of("sub", sub, "email", email, "email_verified", true, "name", "Riley Google", "nonce", "n-123"));
    }

    ResultActions signIn(String provider, String idToken, String nonce, boolean acceptTerms) throws Exception {
        String body = "{\"idToken\":\"%s\",\"nonce\":%s,\"acceptTerms\":%s,\"timezone\":\"America/Halifax\",\"currency\":\"CAD\"}"
                .formatted(idToken, nonce == null ? "null" : "\"" + nonce + "\"", acceptTerms);
        return mvc.perform(post("/api/v1/auth/social/" + provider).header("X-Client-Type", "mobile")
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    static String email() {
        return "social-" + UUID.randomUUID() + "@example.com";
    }

    String register(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"%s\",\"password\":\"correct-horse-battery\",\"displayName\":\"Alex\",\"acceptTerms\":true}".formatted(email)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    }

    int passwordLogin(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"correct-horse-battery\"}".formatted(email))).andReturn().getResponse().getStatus();
    }

    @Test
    void providersShowsWhatIsConfigured() throws Exception {
        mvc.perform(get("/api/v1/auth/providers")).andExpect(status().isOk())
                .andExpect(jsonPath("$.google.enabled").value(true))
                .andExpect(jsonPath("$.google.clientId").value("web-client.apps.googleusercontent.com"))
                .andExpect(jsonPath("$.apple.clientId").value("com.pocketwise.web"));
    }

    @Test
    void newGoogleUserNeedsTermsThenSignsInAgainAsTheSameAccount() throws Exception {
        String sub = UUID.randomUUID().toString();
        String email = email();
        signIn("google", googleToken(sub, email), "n-123", false).andExpect(status().isBadRequest());

        String first = signIn("google", googleToken(sub, email), "n-123", true).andExpect(status().isOk())
                .andExpect(jsonPath("$.user.emailVerified").value(true))
                .andExpect(jsonPath("$.user.hasPassword").value(false))
                .andExpect(jsonPath("$.user.displayName").value("Riley Google"))
                .andExpect(jsonPath("$.user.timezone").value("America/Halifax"))
                .andReturn().getResponse().getContentAsString();
        String second = signIn("google", googleToken(sub, email), "n-123", false).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(second, "$.user.id")).isEqualTo(JsonPath.read(first, "$.user.id"));
        // No password to guess: password sign-in for this account fails.
        assertThat(passwordLogin(email)).isEqualTo(401);
    }

    @Test
    void rejectsTokensThatDoNotCheckOut() throws Exception {
        String sub = UUID.randomUUID().toString();
        String email = email();
        // Signed by someone else's key.
        signIn("google", token(OTHER_KEY, Map.of("sub", sub, "email", email, "email_verified", true)), null, true)
                .andExpect(status().isUnauthorized());
        // Meant for another app.
        signIn("google", token(KEY, Map.of("sub", sub, "email", email, "email_verified", true, "aud", "someone-else")), null, true)
                .andExpect(status().isUnauthorized());
        // Wrong issuer.
        signIn("google", token(KEY, Map.of("sub", sub, "email", email, "email_verified", true, "iss", "https://evil.example")), null, true)
                .andExpect(status().isUnauthorized());
        // Expired.
        signIn("google", token(KEY, Map.of("sub", sub, "email", email, "email_verified", true,
                "exp", new Date(System.currentTimeMillis() - 3_600_000))), null, true).andExpect(status().isUnauthorized());
        // Replayed with another nonce, or with none.
        signIn("google", googleToken(sub, email), "other", true).andExpect(status().isUnauthorized());
        signIn("google", googleToken(sub, email), null, true).andExpect(status().isUnauthorized());
        // Unconfirmed email at the provider.
        signIn("google", token(KEY, Map.of("sub", sub, "email", email, "email_verified", false)), null, true)
                .andExpect(status().isBadRequest());
        // Not a provider.
        signIn("facebook", googleToken(sub, email), "n-123", true).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = ?", Integer.class, email)).isZero();
    }

    @Test
    void linksToAVerifiedAccountAndKeepsItsPassword() throws Exception {
        String email = email();
        String registered = register(email);
        jdbc.update("UPDATE users SET email_verified_at = now() WHERE email = ?", email);
        String signedIn = signIn("google", googleToken(UUID.randomUUID().toString(), email), "n-123", false)
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.hasPassword").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat((String) JsonPath.read(signedIn, "$.user.id")).isEqualTo(JsonPath.read(registered, "$.user.id"));
        assertThat(passwordLogin(email)).isEqualTo(200);
    }

    @Test
    void takingOverAnUnconfirmedAccountRemovesThePasswordSomeoneElseMayHaveSet() throws Exception {
        String email = email();
        String registered = register(email); // never confirmed: whoever registered may not own the address
        String refresh = JsonPath.read(registered, "$.refreshToken");
        signIn("google", googleToken(UUID.randomUUID().toString(), email), "n-123", false)
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.hasPassword").value(false));
        assertThat(passwordLogin(email)).isEqualTo(401);
        mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile").contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"%s\"}".formatted(refresh))).andExpect(status().isUnauthorized());
    }

    @Test
    void appleWithHashedNonceAndStringClaims() throws Exception {
        String email = email();
        String raw = "raw-nonce-" + UUID.randomUUID();
        String idToken = token(KEY, Map.of("iss", "https://appleid.apple.com", "aud", "com.pocketwise.app",
                "sub", "001234." + UUID.randomUUID(), "email", email, "email_verified", "true",
                "nonce", IdTokenVerifier.sha256Hex(raw)));
        String body = "{\"idToken\":\"%s\",\"nonce\":\"%s\",\"acceptTerms\":true,\"displayName\":\"Sam Apple\"}".formatted(idToken, raw);
        mvc.perform(post("/api/v1/auth/social/apple").header("X-Client-Type", "mobile").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.displayName").value("Sam Apple"));
    }

    @Test
    void accountsWithoutPasswordAreDeletedWithConfirmationAndUnlinked() throws Exception {
        String sub = UUID.randomUUID().toString();
        String email = email();
        String res = signIn("google", googleToken(sub, email), "n-123", true).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String access = JsonPath.read(res, "$.accessToken");
        mvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + access)
                .contentType(MediaType.APPLICATION_JSON).content("{\"confirmation\":\"DELETE\"}")).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_identities WHERE subject = ?", Integer.class, sub)).isZero();
        // Signing in again is a fresh start, and asks for the terms again.
        signIn("google", googleToken(sub, email), "n-123", false).andExpect(status().isBadRequest());
    }
}
