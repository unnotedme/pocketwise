package com.pocketwise.auth.social;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.auth.service.AuthService;
import com.pocketwise.auth.service.Session;
import com.pocketwise.auth.service.SessionService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.time.TimeZones;
import com.pocketwise.user.entity.ConsentType;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import com.pocketwise.user.service.UserService;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign in with Google or Apple:
 * <ol>
 *   <li>Known provider account (provider + subject): sign in.</li>
 *   <li>Otherwise, an active Pocketwise account with the same email, and the provider says the email is verified:
 *       link it and sign in. If that account had never confirmed its email, its password is removed and its
 *       sessions revoked: whoever set it never proved they own the address (account pre-hijacking).</li>
 *   <li>Otherwise create an account (terms must be accepted), with the email already verified.</li>
 * </ol>
 */
@Service
public class SocialSignInService {

    private final IdTokenVerifier verifier;
    private final UserRepository users;
    private final UserService userService;
    private final SessionService sessions;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public SocialSignInService(IdTokenVerifier verifier, UserRepository users, UserService userService,
            SessionService sessions, AuditService audit, JdbcTemplate jdbc, Clock clock) {
        this.verifier = verifier;
        this.users = users;
        this.userService = userService;
        this.sessions = sessions;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public Session signIn(SocialProvider provider, SocialSignInRequest request, String userAgent, String ip) {
        IdTokenVerifier.VerifiedIdentity id = verifier.verify(provider, request.idToken(), request.nonce());

        Optional<UUID> linked = jdbc.queryForList(
                "SELECT user_id FROM user_identities WHERE provider = ? AND subject = ?", UUID.class, provider.name(), id.subject())
                .stream().findFirst();
        if (linked.isPresent()) {
            User user = userService.requireActive(linked.get());
            jdbc.update("UPDATE user_identities SET last_used_at = now() WHERE provider = ? AND subject = ?", provider.name(), id.subject());
            audit.record(AuditAction.SOCIAL_SIGN_IN, user.getId(), "user", user.getId(), Map.of("provider", provider.name()), ip);
            return sessions.startSession(user, userAgent);
        }

        if (id.email() == null || id.email().isBlank() || !id.emailVerified()) {
            throw ApiException.validation("Your " + label(provider) + " account didn't share a confirmed email address, which we need to sign you in.");
        }
        String email = User.normalizeEmail(id.email());
        Optional<User> existing = users.findActiveByEmail(email);
        User user;
        if (existing.isPresent()) {
            user = existing.get();
            if (!user.isEmailVerified()) {
                user.changePasswordHash(null);
                sessions.revokeAll(user.getId());
            }
            user.markEmailVerified(clock.instant());
            user = users.saveAndFlush(user);
            link(user.getId(), provider, id.subject());
            audit.record(AuditAction.SOCIAL_IDENTITY_LINKED, user.getId(), "user", user.getId(), Map.of("provider", provider.name()), ip);
        } else {
            if (!Boolean.TRUE.equals(request.acceptTerms())) {
                throw ApiException.validation("Please accept the terms and privacy policy to create your account.");
            }
            user = new User(email, null, displayName(request.displayName(), id.name(), email));
            if (request.timezone() != null && TimeZones.isValid(request.timezone())) {
                user.updateTimezone(request.timezone());
            }
            if (request.currency() != null && Currencies.isSupported(request.currency())) {
                user.updateDefaultCurrency(request.currency());
            }
            user.markEmailVerified(clock.instant());
            user = users.saveAndFlush(user);
            userService.recordConsent(user.getId(), ConsentType.TERMS, true, AuthService.CURRENT_TERMS_VERSION, null);
            userService.recordConsent(user.getId(), ConsentType.PRIVACY_POLICY, true, AuthService.CURRENT_TERMS_VERSION, null);
            link(user.getId(), provider, id.subject());
            // The short form joins this transaction; the long form writes in its own and can't see the new user yet.
            audit.record(AuditAction.USER_REGISTERED, user.getId(), ip);
            audit.record(AuditAction.SOCIAL_SIGN_IN, user.getId(), ip);
            return sessions.startSession(user, userAgent);
        }
        audit.record(AuditAction.SOCIAL_SIGN_IN, user.getId(), "user", user.getId(), Map.of("provider", provider.name()), ip);
        return sessions.startSession(user, userAgent);
    }

    /** Providers linked to this user, e.g. ["GOOGLE"]. */
    public List<String> linkedProviders(UUID userId) {
        return jdbc.queryForList("SELECT provider FROM user_identities WHERE user_id = ? ORDER BY provider", String.class, userId);
    }

    private void link(UUID userId, SocialProvider provider, String subject) {
        jdbc.update("INSERT INTO user_identities (id, user_id, provider, subject) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), userId, provider.name(), subject);
    }

    static String displayName(String fromClient, String fromToken, String email) {
        for (String candidate : new String[] {fromClient, fromToken}) {
            if (candidate != null && !candidate.isBlank()) {
                String s = candidate.strip();
                return s.length() > 100 ? s.substring(0, 100) : s;
            }
        }
        String local = email.substring(0, email.indexOf('@'));
        return local.length() > 100 ? local.substring(0, 100) : local;
    }

    private static String label(SocialProvider p) {
        return p == SocialProvider.GOOGLE ? "Google" : "Apple";
    }
}
