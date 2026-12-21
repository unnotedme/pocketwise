package com.pocketwise.household.entity;

/** EXPIRED is derived from {@code expiresAt}, never stored. */
public enum InvitationStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    REVOKED,
    EXPIRED
}
