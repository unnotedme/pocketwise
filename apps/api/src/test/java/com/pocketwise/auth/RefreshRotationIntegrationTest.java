package com.pocketwise.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.audit.repository.AuditLogRepository;
import com.pocketwise.auth.repository.RefreshTokenRepository;
import com.pocketwise.common.crypto.SecureTokens;
import com.pocketwise.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

/** Refresh-token rotation: the short tolerance for interrupted refreshes, and reuse detection outside it. */
@IntegrationTest
class RefreshRotationIntegrationTest {

    static final String PASSWORD = "correct-horse-battery";

    @Autowired MockMvc mvc;
    @Autowired AuditLogRepository auditLogs;
    @Autowired RefreshTokenRepository refreshTokens;
    @Autowired JdbcTemplate jdbc;

    UUID userId;
    String access;
    String first;

    @BeforeEach
    void register() throws Exception {
        String body = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"email":"user-%s@example.com","password":"%s","displayName":"Alex","acceptTerms":true}
                                """.formatted(UUID.randomUUID(), PASSWORD)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        userId = UUID.fromString(JsonPath.read(body, "$.user.id"));
        access = JsonPath.read(body, "$.accessToken");
        first = JsonPath.read(body, "$.refreshToken");
    }

    MockHttpServletResponse refresh(String token) throws Exception {
        return mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + token + "\"}"))
                .andReturn().getResponse();
    }

    String rotate(String token) throws Exception {
        MockHttpServletResponse response = refresh(token);
        assertThat(response.getStatus()).isEqualTo(200);
        return JsonPath.read(response.getContentAsString(), "$.refreshToken");
    }

    void assertRefused(String token) throws Exception {
        MockHttpServletResponse response = refresh(token);
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat((String) JsonPath.read(response.getContentAsString(), "$.code")).isEqualTo("SESSION_EXPIRED");
    }

    void logout(String token) throws Exception {
        mvc.perform(post("/api/v1/auth/logout").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + token + "\"}"))
                .andExpect(status().isNoContent());
    }

    /** Moves a rotation into the past, as if the grace window (30 s) had gone by. */
    void ageRotation(String token) {
        int rows = jdbc.update("UPDATE refresh_tokens SET revoked_at = revoked_at - interval '31 seconds' WHERE token_hash = ?",
                SecureTokens.sha256Hex(token));
        assertThat(rows).isEqualTo(1);
    }

    long reuseAudits() {
        return auditLogs.findByActorUserIdOrderByCreatedAtDesc(userId).stream()
                .filter(a -> a.getAction().equals("REFRESH_TOKEN_REUSE_DETECTED")).count();
    }

    long liveTokens() {
        return refreshTokens.countByUserIdAndRevokedAtIsNull(userId);
    }

    @Test
    void retryWithinTheWindowGetsTheSameReplacementAndKeepsTheSession() throws Exception {
        String second = rotate(first);
        assertThat(second).isNotEqualTo(first).hasSize(43);

        assertThat(rotate(first)).isEqualTo(second);
        assertThat(rotate(first)).isEqualTo(second);

        assertThat(liveTokens()).isEqualTo(1);
        assertThat(reuseAudits()).isZero();
        assertThat(rotate(second)).isNotIn(first, second);
    }

    @Test
    void webRetryStoresTheReplacementInTheCookieOnly() throws Exception {
        String second = rotate(first);
        MockHttpServletResponse retry = mvc.perform(post("/api/v1/auth/refresh").cookie(new Cookie("pw_refresh", first))
                .header("X-Pocketwise-Client", "web")).andReturn().getResponse();
        assertThat(retry.getStatus()).isEqualTo(200);
        assertThat(retry.getCookie("pw_refresh").getValue()).isEqualTo(second);
        assertThat(retry.getCookie("pw_refresh").isHttpOnly()).isTrue();
        assertThat(retry.getContentAsString()).doesNotContain(second);
    }

    @Test
    void retryAfterAnotherTabRotatedAgainGetsTheLiveToken() throws Exception {
        String third = rotate(rotate(first));
        assertThat(rotate(first)).isEqualTo(third);
        assertThat(liveTokens()).isEqualTo(1);
        assertThat(reuseAudits()).isZero();
    }

    @Test
    void tabsRefreshingAtTheSameTimeConvergeOnOneToken() throws Exception {
        int tabs = 4;
        CyclicBarrier start = new CyclicBarrier(tabs);
        Callable<String> tab = () -> {
            start.await();
            return rotate(first);
        };
        try (var pool = Executors.newFixedThreadPool(tabs)) {
            List<Future<String>> results = pool.invokeAll(List.of(tab, tab, tab, tab));
            String expected = results.getFirst().get();
            for (Future<String> result : results) {
                assertThat(result.get()).isEqualTo(expected);
            }
        }
        assertThat(liveTokens()).isEqualTo(1);
        assertThat(reuseAudits()).isZero();
    }

    @Test
    void reuseAfterTheWindowRevokesTheFamilyAndIsAudited() throws Exception {
        String second = rotate(first);
        ageRotation(first);

        assertRefused(first);
        assertThat(reuseAudits()).isEqualTo(1);
        assertThat(liveTokens()).isZero();
        assertRefused(second);
    }

    @Test
    void retriesDoNotExtendTheWindow() throws Exception {
        rotate(first);
        rotate(first);
        ageRotation(first);
        assertRefused(first);
    }

    @Test
    void familyRevocationClosesTheWindow() throws Exception {
        String second = rotate(first);
        String third = rotate(second);
        ageRotation(first);
        assertRefused(first); // theft detected: revokes the family

        assertRefused(second); // rotated moments ago, but its replacement is no longer live
        assertRefused(third);
        assertThat(liveTokens()).isZero();
    }

    @Test
    void tokenRevokedByLogoutIsRefusedImmediately() throws Exception {
        logout(first);
        assertRefused(first);
        assertThat(liveTokens()).isZero();
    }

    @Test
    void logoutClosesTheWindowForTokensRotatedJustBefore() throws Exception {
        String second = rotate(first);
        logout(second);
        assertRefused(first);
        assertRefused(second);
    }

    @Test
    void logoutWithATokenRotatedJustBeforeAlsoEndsItsReplacement() throws Exception {
        String second = rotate(first); // the response was lost: the browser still holds the first token
        logout(first);
        assertRefused(first);
        assertRefused(second);
        assertThat(liveTokens()).isZero();
    }

    @Test
    void passwordChangeClosesTheWindow() throws Exception {
        String second = rotate(first);
        mvc.perform(put("/api/v1/users/me/password").header("Authorization", "Bearer " + access)
                        .header("X-Client-Type", "mobile").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"another-long-pass\"}"))
                .andExpect(status().isOk());
        assertRefused(first);
        assertRefused(second);
        assertThat(liveTokens()).isEqualTo(1); // only the new session from the password change
    }
}
