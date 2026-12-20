package com.pocketwise.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.audit.repository.AuditLogRepository;
import com.pocketwise.support.CapturingEmailSender;
import com.pocketwise.support.IntegrationTest;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@IntegrationTest
class AuthFlowIntegrationTest {

    static final String PASSWORD = "correct-horse-battery";

    @Autowired MockMvc mvc;
    @Autowired CapturingEmailSender emails;
    @Autowired AuditLogRepository auditLogs;

    static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    String registerJson(String email) {
        return """
                {"email":"%s","password":"%s","displayName":"Alex","acceptTerms":true}
                """.formatted(email, PASSWORD);
    }

    /** Registers as the mobile client and returns the response body. */
    String registerMobile(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                        .contentType(MediaType.APPLICATION_JSON).content(registerJson(email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    String login(String email, String password, boolean mobile) throws Exception {
        var req = post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password));
        if (mobile) {
            req.header("X-Client-Type", "mobile");
        }
        return mvc.perform(req).andReturn().getResponse().getContentAsString();
    }

    @Nested
    class Registration {

        @Test
        void webRegistrationSetsHttpOnlyCookieAndHidesRefreshTokenFromBody() throws Exception {
            String email = uniqueEmail();
            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(registerJson(email)))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andExpect(jsonPath("$.refreshToken").doesNotExist())
                    .andExpect(jsonPath("$.user.email").value(email))
                    .andExpect(jsonPath("$.user.defaultCurrency").value("CAD"))
                    .andExpect(jsonPath("$.user.timezone").value("America/Halifax"))
                    .andExpect(jsonPath("$.user.emailVerified").value(false))
                    .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                    .andExpect(cookie().httpOnly("pw_refresh", true))
                    .andExpect(cookie().path("pw_refresh", "/api/v1/auth"))
                    .andExpect(cookie().sameSite("pw_refresh", "Lax"));
        }

        @Test
        void mobileRegistrationReturnsRefreshTokenInBody() throws Exception {
            String body = registerMobile(uniqueEmail());
            assertThat((String) JsonPath.read(body, "$.refreshToken")).hasSize(43);
        }

        @Test
        void emailIsNormalizedAndDuplicatesRejected() throws Exception {
            String email = uniqueEmail();
            registerMobile(email);
            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content(registerJson(email.toUpperCase())))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));
        }

        @Test
        void validationErrorsUseProblemDetails() throws Exception {
            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"nope\",\"password\":\"short\",\"displayName\":\"\",\"acceptTerms\":false}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(header().string("Content-Type", "application/problem+json"))
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.errors.length()").value(4));
        }

        @Test
        void rejectsUnknownTimezoneAndUnsupportedCurrency() throws Exception {
            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"%s","password":"%s","displayName":"A","acceptTerms":true,"timezone":"Mars/Base"}
                                    """.formatted(uniqueEmail(), PASSWORD)))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"%s","password":"%s","displayName":"A","acceptTerms":true,"currency":"XYZ"}
                                    """.formatted(uniqueEmail(), PASSWORD)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void recordsTermsConsentAndAuditEvent() throws Exception {
            String body = registerMobile(uniqueEmail());
            String access = JsonPath.read(body, "$.accessToken");
            UUID userId = UUID.fromString(JsonPath.read(body, "$.user.id"));
            mvc.perform(get("/api/v1/users/me/consents").header("Authorization", "Bearer " + access))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[?(@.type=='TERMS')].granted").value(true));
            assertThat(auditLogs.findByActorUserIdOrderByCreatedAtDesc(userId))
                    .extracting(a -> a.getAction()).contains("USER_REGISTERED");
        }
    }

    @Nested
    class Login {

        @Test
        void wrongPasswordAndUnknownEmailGiveTheSameError() throws Exception {
            String email = uniqueEmail();
            registerMobile(email);
            assertThat((String) JsonPath.read(login(email, "wrong-password-123", false), "$.code")).isEqualTo("INVALID_CREDENTIALS");
            assertThat((String) JsonPath.read(login(uniqueEmail(), PASSWORD, false), "$.code")).isEqualTo("INVALID_CREDENTIALS");
        }

        @Test
        void successfulLoginReturnsAccessTokenUsableForProfile() throws Exception {
            String email = uniqueEmail();
            registerMobile(email);
            String access = JsonPath.read(login(email.toUpperCase(), PASSWORD, false), "$.accessToken");
            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + access))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(email));
        }

        @Test
        void locksOutAfterRepeatedFailures() throws Exception {
            String email = uniqueEmail();
            registerMobile(email);
            for (int i = 0; i < 5; i++) {
                login(email, "wrong-password-123", false);
            }
            assertThat((String) JsonPath.read(login(email, PASSWORD, false), "$.code")).isEqualTo("RATE_LIMITED");
        }

        @Test
        void protectedEndpointsRequireValidToken() throws Exception {
            mvc.perform(get("/api/v1/users/me"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer not-a-jwt"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class Sessions {

        @Test
        void refreshRotatesTokenAndDetectsReuse() throws Exception {
            String first = JsonPath.read(registerMobile(uniqueEmail()), "$.refreshToken");

            String rotatedBody = mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + first + "\"}"))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            String second = JsonPath.read(rotatedBody, "$.refreshToken");
            assertThat(second).isNotEqualTo(first);

            // Reusing the old token is treated as theft: rejected, and the whole family is revoked.
            mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + first + "\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
            mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + second + "\"}"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void cookieRefreshRequiresClientHeader() throws Exception {
            MvcResult reg = mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content(registerJson(uniqueEmail())))
                    .andReturn();
            Cookie refresh = reg.getResponse().getCookie("pw_refresh");
            assertThat(refresh).isNotNull();

            mvc.perform(post("/api/v1/auth/refresh").cookie(refresh)).andExpect(status().isForbidden());
            mvc.perform(post("/api/v1/auth/refresh").cookie(refresh).header("X-Pocketwise-Client", "web"))
                    .andExpect(status().isOk())
                    .andExpect(cookie().exists("pw_refresh"))
                    .andExpect(jsonPath("$.refreshToken").doesNotExist());
        }

        @Test
        void logoutRevokesRefreshToken() throws Exception {
            String refresh = JsonPath.read(registerMobile(uniqueEmail()), "$.refreshToken");
            mvc.perform(post("/api/v1/auth/logout").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + refresh + "\"}"))
                    .andExpect(status().isNoContent());
            mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + refresh + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class EmailAndPassword {

        @Test
        void verificationTokenConfirmsEmailOnce() throws Exception {
            String email = uniqueEmail();
            String access = JsonPath.read(registerMobile(email), "$.accessToken");
            String token = emails.lastTokenFor(email, "Confirm").orElseThrow();

            mvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + token + "\"}"))
                    .andExpect(status().isNoContent());
            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + access))
                    .andExpect(jsonPath("$.emailVerified").value(true));
            mvc.perform(post("/api/v1/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + token + "\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_TOKEN"));
        }

        @Test
        void forgotPasswordDoesNotRevealWhetherEmailExists() throws Exception {
            String unknown = uniqueEmail();
            mvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + unknown + "\"}"))
                    .andExpect(status().isAccepted());
            assertThat(emails.sentTo(unknown)).isEmpty();
        }

        @Test
        void resetPasswordChangesCredentialsAndRevokesSessions() throws Exception {
            String email = uniqueEmail();
            String oldRefresh = JsonPath.read(registerMobile(email), "$.refreshToken");
            mvc.perform(post("/api/v1/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + email + "\"}"))
                    .andExpect(status().isAccepted());
            String token = emails.lastTokenFor(email, "Reset").orElseThrow();

            mvc.perform(post("/api/v1/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"token\":\"" + token + "\",\"newPassword\":\"a-brand-new-passphrase\"}"))
                    .andExpect(status().isNoContent());

            mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + oldRefresh + "\"}"))
                    .andExpect(status().isUnauthorized());
            assertThat((String) JsonPath.read(login(email, PASSWORD, false), "$.code")).isEqualTo("INVALID_CREDENTIALS");
            assertThat((String) JsonPath.read(login(email, "a-brand-new-passphrase", false), "$.accessToken")).isNotBlank();
        }

        @Test
        void changePasswordRequiresCurrentPasswordAndIssuesNewSession() throws Exception {
            String email = uniqueEmail();
            String body = registerMobile(email);
            String access = JsonPath.read(body, "$.accessToken");
            String oldRefresh = JsonPath.read(body, "$.refreshToken");

            mvc.perform(put("/api/v1/users/me/password").header("Authorization", "Bearer " + access)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"nope-nope-nope\",\"newPassword\":\"another-long-pass\"}"))
                    .andExpect(status().isUnauthorized());
            mvc.perform(put("/api/v1/users/me/password").header("Authorization", "Bearer " + access)
                            .header("X-Client-Type", "mobile").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"currentPassword\":\"" + PASSWORD + "\",\"newPassword\":\"another-long-pass\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.refreshToken").isNotEmpty());
            mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + oldRefresh + "\"}"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class Profile {

        @Test
        void updatesPreferencesWithValidation() throws Exception {
            String access = JsonPath.read(registerMobile(uniqueEmail()), "$.accessToken");
            mvc.perform(patch("/api/v1/users/me").header("Authorization", "Bearer " + access)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"timezone\":\"Nowhere/Land\"}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(patch("/api/v1/users/me").header("Authorization", "Bearer " + access)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"timezone\":\"America/Toronto\",\"defaultCurrency\":\"USD\",\"budgetingMode\":\"PERSONAL_AND_HOUSEHOLD\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.timezone").value("America/Toronto"))
                    .andExpect(jsonPath("$.defaultCurrency").value("USD"))
                    .andExpect(jsonPath("$.budgetingMode").value("PERSONAL_AND_HOUSEHOLD"))
                    .andExpect(jsonPath("$.displayName").value("Alex"));
            mvc.perform(post("/api/v1/users/me/onboarding/complete").header("Authorization", "Bearer " + access))
                    .andExpect(jsonPath("$.onboardingCompleted").value(true));
        }

        @Test
        void deletingAccountAnonymizesAndFreesEmail() throws Exception {
            String email = uniqueEmail();
            String body = registerMobile(email);
            String access = JsonPath.read(body, "$.accessToken");
            String refresh = JsonPath.read(body, "$.refreshToken");

            mvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + access)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"wrong-password-x\"}"))
                    .andExpect(status().isUnauthorized());
            mvc.perform(delete("/api/v1/users/me").header("Authorization", "Bearer " + access)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"" + PASSWORD + "\"}"))
                    .andExpect(status().isNoContent());

            // Still-unexpired access token no longer works for a deleted account.
            mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + access))
                    .andExpect(status().isUnauthorized());
            mvc.perform(post("/api/v1/auth/refresh").header("X-Client-Type", "mobile")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"refreshToken\":\"" + refresh + "\"}"))
                    .andExpect(status().isUnauthorized());
            assertThat((String) JsonPath.read(login(email, PASSWORD, false), "$.code")).isEqualTo("INVALID_CREDENTIALS");
            registerMobile(email);
        }
    }

    @Nested
    class Meta {

        @Test
        void publicMetaEndpoints() throws Exception {
            mvc.perform(get("/api/v1/meta/currencies"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].code").value("CAD"));
            mvc.perform(get("/api/v1/meta/timezones"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[1]").value("America/Halifax"));
            mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        }
    }
}
