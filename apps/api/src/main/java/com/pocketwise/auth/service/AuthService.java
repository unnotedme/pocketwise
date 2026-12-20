package com.pocketwise.auth.service;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.auth.dto.RegisterRequest;
import com.pocketwise.auth.entity.TokenPurpose;
import com.pocketwise.auth.entity.UserToken;
import com.pocketwise.auth.repository.UserTokenRepository;
import com.pocketwise.common.crypto.SecureTokens;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.common.money.Currencies;
import com.pocketwise.common.time.TimeZones;
import com.pocketwise.config.PocketwiseProperties;
import com.pocketwise.notification.email.AuthEmails;
import com.pocketwise.security.RateLimiter;
import com.pocketwise.user.entity.ConsentType;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import com.pocketwise.user.service.UserService;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    public static final String CURRENT_TERMS_VERSION = "2026-12";

    private final UserRepository users;
    private final UserTokenRepository userTokens;
    private final UserService userService;
    private final SessionService sessions;
    private final PasswordEncoder passwordEncoder;
    private final AuthEmails emails;
    private final AuditService audit;
    private final RateLimiter rateLimiter;
    private final PocketwiseProperties properties;
    private final Clock clock;
    /** Used to equalize timing when the email is unknown (mitigates account enumeration). */
    private final String dummyHash;

    public AuthService(UserRepository users, UserTokenRepository userTokens, UserService userService,
            SessionService sessions, PasswordEncoder passwordEncoder, AuthEmails emails, AuditService audit,
            RateLimiter rateLimiter, PocketwiseProperties properties, Clock clock) {
        this.users = users;
        this.userTokens = userTokens;
        this.userService = userService;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.emails = emails;
        this.audit = audit;
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.clock = clock;
        this.dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public Session register(RegisterRequest request, String userAgent, String ip) {
        String email = User.normalizeEmail(request.email());
        if (users.existsActiveByEmail(email)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        User user = new User(email, passwordEncoder.encode(request.password()), request.displayName());
        if (request.timezone() != null) {
            if (!TimeZones.isValid(request.timezone())) {
                throw ApiException.validation("Unknown timezone");
            }
            user.updateTimezone(request.timezone());
        }
        if (request.currency() != null) {
            if (!Currencies.isSupported(request.currency())) {
                throw ApiException.validation("Currency is not supported yet");
            }
            user.updateDefaultCurrency(request.currency());
        }
        users.save(user);
        userService.recordConsent(user.getId(), ConsentType.TERMS, true, CURRENT_TERMS_VERSION, null);
        userService.recordConsent(user.getId(), ConsentType.PRIVACY_POLICY, true, CURRENT_TERMS_VERSION, null);

        emails.sendVerification(user.getEmail(), user.getDisplayName(), createToken(user.getId(), TokenPurpose.EMAIL_VERIFICATION));
        audit.record(AuditAction.USER_REGISTERED, user.getId(), ip);
        return sessions.startSession(user, userAgent);
    }

    @Transactional
    public Session login(String rawEmail, String password, String userAgent, String ip) {
        String email = User.normalizeEmail(rawEmail);
        String failureKey = "login-fail:" + SecureTokens.sha256Hex(email);
        int maxFailures = properties.rateLimit().loginFailuresPerWindow();
        if (rateLimiter.isBlocked(failureKey, maxFailures)) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
        Optional<User> found = users.findActiveByEmail(email);
        String hash = found.map(User::getPasswordHash).orElse(dummyHash);
        boolean matches = hash != null && passwordEncoder.matches(password, hash);
        if (found.isEmpty() || !matches) {
            rateLimiter.tryAcquire(failureKey, maxFailures, properties.rateLimit().loginFailureWindow());
            audit.record(AuditAction.USER_LOGIN_FAILED, found.map(User::getId).orElse(null), "user",
                    found.map(User::getId).orElse(null), Map.of(), ip);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        rateLimiter.reset(failureKey);
        User user = found.get();
        audit.record(AuditAction.USER_LOGGED_IN, user.getId(), ip);
        return sessions.startSession(user, userAgent);
    }

    @Transactional
    public void logout(String rawRefreshToken, String ip) {
        sessions.revoke(rawRefreshToken);
    }

    @Transactional
    public void verifyEmail(String rawToken, String ip) {
        UserToken token = consumeToken(rawToken, TokenPurpose.EMAIL_VERIFICATION);
        User user = userService.requireActiveOr(token.getUserId(), () -> new ApiException(ErrorCode.INVALID_TOKEN));
        user.markEmailVerified(clock.instant());
        users.save(user);
        audit.record(AuditAction.EMAIL_VERIFIED, user.getId(), ip);
    }

    @Transactional
    public void resendVerification(UUID userId) {
        User user = userService.requireActive(userId);
        if (user.isEmailVerified()) {
            return;
        }
        String key = "resend-verify:" + userId;
        if (!rateLimiter.tryAcquire(key, 3, java.time.Duration.ofHours(1))) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
        emails.sendVerification(user.getEmail(), user.getDisplayName(), createToken(userId, TokenPurpose.EMAIL_VERIFICATION));
    }

    /** Always succeeds from the caller's perspective so the endpoint cannot be used to discover accounts. */
    @Transactional
    public void forgotPassword(String rawEmail, String ip) {
        String email = User.normalizeEmail(rawEmail);
        if (!rateLimiter.tryAcquire("forgot:" + SecureTokens.sha256Hex(email), 3, java.time.Duration.ofHours(1))) {
            return;
        }
        users.findActiveByEmail(email).ifPresent(user -> {
            emails.sendPasswordReset(user.getEmail(), user.getDisplayName(), createToken(user.getId(), TokenPurpose.PASSWORD_RESET));
            audit.record(AuditAction.PASSWORD_RESET_REQUESTED, user.getId(), ip);
        });
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword, String ip) {
        UserToken token = consumeToken(rawToken, TokenPurpose.PASSWORD_RESET);
        User user = userService.requireActiveOr(token.getUserId(), () -> new ApiException(ErrorCode.INVALID_TOKEN));
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        // Possession of the reset link proves control of the inbox.
        user.markEmailVerified(clock.instant());
        users.save(user);
        sessions.revokeAll(user.getId());
        audit.record(AuditAction.PASSWORD_RESET_COMPLETED, user.getId(), ip);
    }

    private String createToken(UUID userId, TokenPurpose purpose) {
        Instant now = clock.instant();
        userTokens.invalidateOutstanding(userId, purpose, now);
        String raw = SecureTokens.generate();
        userTokens.save(new UserToken(userId, purpose, SecureTokens.sha256Hex(raw), now.plus(purpose.ttl())));
        return raw;
    }

    private UserToken consumeToken(String rawToken, TokenPurpose purpose) {
        Instant now = clock.instant();
        UserToken token = userTokens.findByTokenHashAndPurpose(SecureTokens.sha256Hex(rawToken), purpose)
                .filter(t -> t.isUsable(now))
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_TOKEN));
        token.markUsed(now);
        return token;
    }
}
