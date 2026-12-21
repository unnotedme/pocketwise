package com.pocketwise.bank.provider;

/** Provider failure with a neutral code. Messages never contain tokens or account numbers. */
public class ProviderException extends RuntimeException {

    public enum Code {
        /** The user must sign in to their bank again (update mode). */
        LOGIN_REQUIRED,
        /** The data changed during a multi-page sync; restart from the previous cursor. */
        SYNC_RESTART,
        /** The user or bank revoked access. */
        REVOKED,
        RATE_LIMITED,
        INVALID_REQUEST,
        UNAVAILABLE,
        /** Webhook signature or freshness check failed. */
        BAD_SIGNATURE
    }

    private final Code code;

    public ProviderException(Code code, String message) {
        super(message);
        this.code = code;
    }

    public Code code() {
        return code;
    }
}
