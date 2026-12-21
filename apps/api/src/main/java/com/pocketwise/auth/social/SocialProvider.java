package com.pocketwise.auth.social;

import java.util.Locale;

public enum SocialProvider {
    GOOGLE,
    APPLE;

    public static SocialProvider fromPath(String value) {
        try {
            return valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw com.pocketwise.common.error.ApiException.notFound();
        }
    }
}
