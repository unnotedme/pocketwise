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
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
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
    private final PocketwiseProperties properties;
    private final AuditService audit;
    private final Clock clock;

    public SessionService(RefreshTokenRepository refreshTokens, UserRepository users, AccessTokenService accessTokens,
            PocketwiseProperties properties, AuditService audit, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.users = users;
        this.accessTokens = accessTokens;
        this.properties = properties;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public Session startSession(User user, String userAgent) {
        return issue(user, UUID.randomUUID(), userAgent).session();
    }

    /**
     * Rotates a refresh token. Presenting an already-revoked token means it was likely stolen: the
     * whole family is revoked and the caller must sign in again.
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
        User user = users.findById(current.getUserId())
                .filter(User::isActive)
                .orElseThrow(() -> new ApiException(ErrorCode.SESSION_EXPIRED));

        Issued next = issue(user, current.getFamilyId(), userAgent);
        current.revoke(now, next.entityId());
        return next.session();
    }

    @Transactional
    public void revoke(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        refreshTokens.findByTokenHash(SecureTokens.sha256Hex(rawRefreshToken))
                .ifPresent(t -> t.revoke(clock.instant(), null));
    }

    @Transactional
    public void revokeAll(UUID userId) {
        refreshTokens.revokeAllForUser(userId, clock.instant());
    }

    private Issued issue(User user, UUID familyId, String userAgent) {
        String raw = SecureTokens.generate();
        RefreshToken entity = new RefreshToken(user.getId(), SecureTokens.sha256Hex(raw), familyId,
                clock.instant().plus(properties.jwt().refreshTokenTtl()), userAgent);
        refreshTokens.save(entity);
        AccessTokenService.IssuedAccessToken access = accessTokens.issue(user.getId());
        return new Issued(entity.getId(), new Session(user, access.value(), access.expiresInSeconds(), raw));
    }

    private record Issued(UUID entityId, Session session) {}
}
