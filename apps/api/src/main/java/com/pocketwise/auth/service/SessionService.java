package com.pocketwise.auth.service;

import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.auth.entity.RefreshToken;
import com.pocketwise.auth.repository.RefreshTokenRepository;
import com.pocketwise.common.crypto.SecureTokens;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.config.PocketwiseProperties;
import com.pocketwise.security.AccessTokenService;
import com.pocketwise.security.RefreshTokenSuccessor;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages refresh-token families: issue, rotate (with reuse detection), revoke. */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    private final RefreshTokenRepository refreshTokens;
    private final UserRepository users;
    private final AccessTokenService accessTokens;
    private final RefreshTokenSuccessor successor;
    private final PocketwiseProperties properties;
    private final AuditService audit;
    private final Clock clock;

    public SessionService(RefreshTokenRepository refreshTokens, UserRepository users, AccessTokenService accessTokens,
            RefreshTokenSuccessor successor, PocketwiseProperties properties, AuditService audit, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.accessTokens = accessTokens;
        this.successor = successor;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public Session startSession(User user, String userAgent) {
        return issue(user, UUID.randomUUID(), SecureTokens.generate(), userAgent).session();
    }

    /**
     * Rotates a refresh token. Presenting an already-revoked token means it was likely stolen: the
     * whole family is revoked and the caller must sign in again.
     *
     * <p>The exception is a token rotated moments ago. A page reloaded before the response arrived, or a second tab
     * refreshing at the same time, still holds it. Within the grace window such a caller gets the replacement that
     * was already issued, never an extra one, so a family has a single live token and later reuse is still caught.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public Session rotate(String rawRefreshToken, String userAgent, String ip) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new ApiException(ErrorCode.SESSION_EXPIRED);
        }
        Instant now = clock.instant();
        RefreshToken current = refreshTokens.findByTokenHashForUpdate(SecureTokens.sha256Hex(rawRefreshToken))
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_EXPIRED));

        if (current.isRevoked()) {
            Optional<String> live = liveReplacement(current, rawRefreshToken, now);
            if (live.isPresent()) {
                log.debug("Refresh token retried within the rotation grace window for user {}", current.getUserId());
                return session(activeUser(current), live.get());
            }
            int revoked = refreshTokens.revokeFamily(current.getFamilyId(), now);
            log.warn("Refresh token reuse detected for user {}; revoked {} tokens in family", current.getUserId(), revoked);
            audit.record(AuditAction.REFRESH_TOKEN_REUSE_DETECTED, current.getUserId(), "user", current.getUserId(),
                    Map.of("familyId", current.getFamilyId().toString()), ip);
            throw new ApiException(ErrorCode.SESSION_EXPIRED);
        }
        if (current.isExpired(now)) {
            current.revoke(now, null);
            throw new ApiException(ErrorCode.SESSION_EXPIRED);
        }
        Issued next = issue(activeUser(current), current.getFamilyId(), successor.of(rawRefreshToken), userAgent);
        current.revoke(now, next.entityId());
        return next.session();
    }

    /**
     * Signs out the login this token belongs to. The whole family is revoked, not just this token: if it was rotated
     * moments ago its replacement is live, and must not stay reachable through the grace window.
     */
    @Transactional
    public void revoke(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokens.findByTokenHashForUpdate(SecureTokens.sha256Hex(rawRefreshToken))
                .ifPresent(t -> refreshTokens.revokeFamily(t.getFamilyId(), clock.instant()));
    }

    @Transactional
    public void revokeAll(UUID userId) {
        refreshTokens.revokeAllForUser(userId, clock.instant());
    }

    /**
     * The family's live token, if {@code current} was rotated within the grace window. Usually that is the direct
     * replacement; it is further along when another tab has already rotated again. Empty when the chain ends in a
     * token revoked by anything other than rotation.
     */
    private Optional<String> liveReplacement(RefreshToken current, String raw, Instant now) {
        RefreshToken token = current;
        String value = raw;
        while (token.wasRotatedWithin(properties.jwt().refreshRotationGrace(), now)) {
            value = successor.of(value);
            Optional<RefreshToken> next = refreshTokens.findByTokenHashForUpdate(SecureTokens.sha256Hex(value));
            if (next.isEmpty()) {
                return Optional.empty(); // the signing secret changed in between
            }
            token = next.get();
        }
        return token.isRevoked() || token.isExpired(now) ? Optional.empty() : Optional.of(value);
    }

    private User activeUser(RefreshToken token) {
        return users.findById(token.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_EXPIRED));
    }

    private Issued issue(User user, UUID familyId, String raw, String userAgent) {
        RefreshToken entity = new RefreshToken(user.getId(), SecureTokens.sha256Hex(raw), familyId,
                clock.instant().plus(properties.jwt().refreshTokenTtl()), userAgent);
        refreshTokens.save(entity);
        return new Issued(entity.getId(), session(user, raw));
    }

    private Session session(User user, String rawRefreshToken) {
        AccessTokenService.IssuedAccessToken access = accessTokens.issue(user.getId());
        return new Session(user, access.value(), access.expiresInSeconds(), rawRefreshToken);
    }

    private record Issued(UUID entityId, Session session) {}
}
