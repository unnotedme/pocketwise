package com.pocketwise.household.entity;

import com.pocketwise.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "household_invitations")
public class HouseholdInvitation extends BaseEntity {

    @Column(name = "household_id", nullable = false, updatable = false)
    private UUID householdId;

    @Column(nullable = false, length = 320, updatable = false)
    private String email;

    @Column(name = "invited_by_user_id")
    private UUID invitedByUserId;

    /** Stored values are PENDING, ACCEPTED, DECLINED and REVOKED; see {@link #effectiveStatus}. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private InvitationStatus status = InvitationStatus.PENDING;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    protected HouseholdInvitation() {}

    public HouseholdInvitation(UUID householdId, String email, UUID invitedByUserId, Instant expiresAt) {
        this.householdId = householdId;
        this.email = email;
        this.invitedByUserId = invitedByUserId;
        this.expiresAt = expiresAt;
    }

    public InvitationStatus effectiveStatus(Instant now) {
        return status == InvitationStatus.PENDING && !now.isBefore(expiresAt) ? InvitationStatus.EXPIRED : status;
    }

    public boolean isOpen(Instant now) {
        return effectiveStatus(now) == InvitationStatus.PENDING;
    }

    public void respond(InvitationStatus outcome, Instant at) {
        this.status = outcome;
        this.respondedAt = at;
    }

    public UUID getHouseholdId() {
        return householdId;
    }

    public String getEmail() {
        return email;
    }

    public UUID getInvitedByUserId() {
        return invitedByUserId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}
