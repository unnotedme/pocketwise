package com.pocketwise.auth.entity;

import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "refresh_tokens")
public class RefreshToken extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    /** All tokens produced by rotating one login share a family; reuse revokes the family. */
    @Column(name = "family_id", nullable = false)
    private UUID familyId;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "replaced_by_id")
    private UUID replacedById;

    @Column(name = "user_agent")
    private String userAgent;

    protected RefreshToken() {}

    public RefreshToken(UUID userId, String tokenHash, UUID familyId, Instant expiresAt, String userAgent) {
        this.userId = userId;
        this.tokenHash = tokenHash;
        this.familyId = familyId;
        this.expiresAt = expiresAt;
        this.userAgent = userAgent;
    }

    public boolean isRevoked() { return revokedAt != null; }

    /**
     * True when this token was revoked by being rotated, less than {@code window} ago. Logout, password changes and
     * family revocation leave no replacement, so tokens they revoked never match.
     */
    public boolean wasRotatedWithin(Duration window, Instant now) {
        return revokedAt != null && replacedById != null && now.isBefore(revokedAt.plus(window));
    }

    public boolean isExpired(Instant now) { return !now.isBefore(expiresAt); }

    public void revoke(Instant at, UUID replacedBy) {
        if (revokedAt == null) {
            revokedAt = at;
            replacedById = replacedBy;
        }
    }

    public UUID getUserId() { return userId; }
    public UUID getFamilyId() { return familyId; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getRevokedAt() { return revokedAt; }
    public UUID getReplacedById() { return replacedById; }
}
