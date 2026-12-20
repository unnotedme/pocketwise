package com.pocketwise.common.web;

/** Helpers that keep personal data out of logs. */
public final class LogSanitizer {

    private LogSanitizer() {}

    /** "jane.doe@example.com" → "j***@example.com". */
    public static String maskEmail(String email) {
        if (email == null) {
            return "null";
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
