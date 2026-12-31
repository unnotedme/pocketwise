package com.pocketwise.bank.entity;

import com.pocketwise.bank.crypto.TokenCipher;
import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A link to one login at one institution through the provider. The access token is stored only encrypted. */
@Entity
@Table(name = "financial_connections")
public class FinancialConnection extends BaseEntity {

    @Column(name = "owner_user_id", nullable = false, updatable = false)
    private UUID ownerUserId;

    @Column(nullable = false, length = 20, updatable = false)
    private String provider;

    @Column(name = "provider_item_id", nullable = false, length = 100, updatable = false)
    private String providerItemId;

    @Column(name = "institution_name", nullable = false, length = 120)
    private String institutionName;

    @Column(name = "encrypted_access_token")
    private byte[] encryptedAccessToken;

    @Column(name = "token_key_id", length = 40)
    private String tokenKeyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ConnectionStatus status = ConnectionStatus.ACTIVE;

    @Column(name = "sync_cursor")
    private String syncCursor;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "last_sync_attempt_at")
    private Instant lastSyncAttemptAt;

    @Column(name = "last_error_code", length = 40)
    private String lastErrorCode;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    protected FinancialConnection() {}

    public FinancialConnection(UUID ownerUserId, String provider, String providerItemId, String institutionName) {
        this.ownerUserId = ownerUserId;
        this.provider = provider;
        this.providerItemId = providerItemId;
        this.institutionName = institutionName == null || institutionName.isBlank() ? "Your bank"
                : institutionName.strip().substring(0, Math.min(120, institutionName.strip().length()));
    }

    public void storeToken(TokenCipher.Sealed sealed) {
        this.encryptedAccessToken = sealed.ciphertext();
        this.tokenKeyId = sealed.keyId();
    }

    public TokenCipher.Sealed sealedToken() {
        if (encryptedAccessToken == null) {
            throw new IllegalStateException("Connection has no token");
        }
        return new TokenCipher.Sealed(tokenKeyId, encryptedAccessToken);
    }

    public void syncAttempted(Instant at) {
        this.lastSyncAttemptAt = at;
    }

    public void synced(String cursor, Instant at) {
        this.syncCursor = cursor;
        this.lastSyncedAt = at;
        this.lastErrorCode = null;
        this.status = ConnectionStatus.ACTIVE;
    }

    public void failed(ConnectionStatus status, String errorCode) {
        this.status = status;
        this.lastErrorCode = errorCode;
    }

    public void repaired() {
        this.status = ConnectionStatus.ACTIVE;
        this.lastErrorCode = null;
    }

    /** Forgets the token for good. */
    public void revoke(Instant at) {
        this.status = ConnectionStatus.REVOKED;
        this.encryptedAccessToken = null;
        this.tokenKeyId = null;
        this.syncCursor = null;
        this.revokedAt = at;
    }

    /** The provider has not handed over any transactions yet: it needs a minute or two after a bank is connected. */
    public boolean isAwaitingFirstTransactions() {
        return status == ConnectionStatus.ACTIVE && (syncCursor == null || syncCursor.isBlank());
    }

    public boolean isLive() {
        return status != ConnectionStatus.REVOKED;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public String getProvider() {
        return provider;
    }

    public String getProviderItemId() {
        return providerItemId;
    }

    public String getInstitutionName() {
        return institutionName;
    }

    public ConnectionStatus getStatus() {
        return status;
    }

    public String getSyncCursor() {
        return syncCursor;
    }

    public Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    public Instant getLastSyncAttemptAt() {
        return lastSyncAttemptAt;
    }

    public String getLastErrorCode() {
        return lastErrorCode;
    }
}
