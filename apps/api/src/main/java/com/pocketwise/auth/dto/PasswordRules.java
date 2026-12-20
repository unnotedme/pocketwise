package com.pocketwise.auth.dto;

/** Length-based policy (NIST SP 800-63B). Mirrored in @pocketwise/validation. */
public final class PasswordRules {
    public static final int MIN = 10;
    public static final int MAX = 128;
    public static final String MESSAGE = "must be between 10 and 128 characters";

    private PasswordRules() {}
}
