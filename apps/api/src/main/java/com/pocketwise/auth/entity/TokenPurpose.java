package com.pocketwise.auth.entity;

import java.time.Duration;

public enum TokenPurpose {
    EMAIL_VERIFICATION(Duration.ofHours(24)),
    PASSWORD_RESET(Duration.ofHours(1));

    private final Duration ttl;

    TokenPurpose(Duration ttl) { this.ttl = ttl; }

    public Duration ttl() { return ttl; }
}
