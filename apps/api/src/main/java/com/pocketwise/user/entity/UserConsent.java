package com.pocketwise.user.entity;

import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Append-only consent history; the latest row per type is the current state. */
@Entity
@Table(name = "user_consents")
public class UserConsent extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_type", nullable = false, length = 40)
    private ConsentType consentType;

    @Column(nullable = false, length = 20)
    private String version;

    @Column(nullable = false)
    private boolean granted;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "ip_hash", length = 64)
    private String ipHash;

    protected UserConsent() {}

    public UserConsent(UUID userId, ConsentType type, String version, boolean granted, Instant recordedAt, String ipHash) {
        this.userId = userId;
        this.consentType = type;
        this.version = version;
        this.granted = granted;
        this.recordedAt = recordedAt;
        this.ipHash = ipHash;
    }

    public UUID getUserId() { return userId; }
    public ConsentType getConsentType() { return consentType; }
    public String getVersion() { return version; }
    public boolean isGranted() { return granted; }
    public Instant getRecordedAt() { return recordedAt; }
}
