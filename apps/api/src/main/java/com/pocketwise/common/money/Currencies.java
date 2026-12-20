package com.pocketwise.common.money;

import java.util.Currency;
import java.util.List;
import java.util.Set;

/** Currencies supported in the initial release (all use two minor-unit digits). */
public final class Currencies {

    public static final String DEFAULT = "CAD";

    public static final List<String> SUPPORTED = List.of("CAD", "USD", "EUR", "GBP", "AUD", "NZD", "MXN", "CHF");

    private static final Set<String> SUPPORTED_SET = Set.copyOf(SUPPORTED);

    private Currencies() {}

    public static boolean isSupported(String code) {
        return code != null && SUPPORTED_SET.contains(code);
    }

    public static String displayName(String code) {
        return Currency.getInstance(code).getDisplayName(java.util.Locale.CANADA);
    }
}
