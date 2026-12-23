package com.pocketwise.transaction.importing;

import com.pocketwise.transaction.importing.StatementModels.DateOrder;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lenient parsing of the dates and amounts found in bank statement exports. */
final class StatementValues {

    private StatementValues() {}

    private static final Map<String, Integer> MONTHS = Map.ofEntries(
            Map.entry("jan", 1), Map.entry("feb", 2), Map.entry("mar", 3), Map.entry("apr", 4), Map.entry("may", 5),
            Map.entry("jun", 6), Map.entry("jul", 7), Map.entry("aug", 8), Map.entry("sep", 9), Map.entry("oct", 10),
            Map.entry("nov", 11), Map.entry("dec", 12),
            // French month abbreviations seen in Quebec exports
            Map.entry("janv", 1), Map.entry("févr", 2), Map.entry("fevr", 2), Map.entry("mars", 3), Map.entry("avr", 4),
            Map.entry("mai", 5), Map.entry("juin", 6), Map.entry("juil", 7), Map.entry("août", 8), Map.entry("aout", 8),
            Map.entry("sept", 9), Map.entry("déc", 12));

    private static final Pattern NUMERIC_DATE = Pattern.compile("^(\\d{1,4})[-/.](\\d{1,2})[-/.](\\d{1,4})$");
    private static final Pattern COMPACT_DATE = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})");
    private static final Pattern DAY_MONTH_YEAR = Pattern.compile("^(\\d{1,2})[- ]([\\p{L}]{3,5})\\.?[- ,]+(\\d{2,4})$");
    private static final Pattern MONTH_DAY_YEAR = Pattern.compile("^([\\p{L}]{3,5})\\.? (\\d{1,2}),? (\\d{4})$");

    /** The three numbers of a numeric date (as written), or null if it isn't one. */
    static int[] numericParts(String raw) {
        Matcher m = NUMERIC_DATE.matcher(clean(raw));
        if (!m.matches()) {
            return null;
        }
        return new int[] {Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3))};
    }

    static boolean looksLikeDate(String raw) {
        return parseDate(raw, DateOrder.MDY) != null || parseDate(raw, DateOrder.DMY) != null;
    }

    /** A date, or null if the text isn't one. {@code order} only matters for numeric dates like 03/04/2026. */
    static LocalDate parseDate(String raw, DateOrder order) {
        String s = clean(raw);
        if (s.isEmpty()) {
            return null;
        }
        try {
            int[] p = numericParts(s);
            if (p != null) {
                if (String.valueOf(p[0]).length() == 4 || p[0] > 31) {
                    return LocalDate.of(p[0], p[1], p[2]); // year first is always y-m-d
                }
                int year = fullYear(p[2]);
                return switch (order) {
                    case DMY -> LocalDate.of(year, p[1], p[0]);
                    case MDY, YMD -> LocalDate.of(year, p[0], p[1]);
                };
            }
            Matcher m = COMPACT_DATE.matcher(s);
            if (m.find() && (s.length() == 8 || !Character.isDigit(s.charAt(8)) || s.length() >= 14)) {
                return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
            }
            m = DAY_MONTH_YEAR.matcher(s);
            if (m.matches()) {
                Integer month = month(m.group(2));
                return month == null ? null : LocalDate.of(fullYear(Integer.parseInt(m.group(3))), month,
                        Integer.parseInt(m.group(1)));
            }
            m = MONTH_DAY_YEAR.matcher(s);
            if (m.matches()) {
                Integer month = month(m.group(1));
                return month == null ? null : LocalDate.of(Integer.parseInt(m.group(3)), month, Integer.parseInt(m.group(2)));
            }
        } catch (DateTimeException | NumberFormatException e) {
            return null;
        }
        return null;
    }

    /**
     * A signed amount, or null if the text isn't one. Handles "$1,234.56", "(12.00)", "12.00-", "12.00 CR/DR",
     * "-$5", and "1 234,56" (decimal comma, as in French Canadian exports) when {@code decimalComma}.
     */
    static BigDecimal parseAmount(String raw, boolean decimalComma) {
        String s = clean(raw).toUpperCase(Locale.ROOT).replace("CAD", "").replace("USD", "").replace("$", "")
                .replace("\u00a0", "").replace("\u202f", "").strip();
        if (s.isEmpty()) {
            return null;
        }
        boolean negative = false;
        if (s.startsWith("(") && s.endsWith(")")) {
            negative = true;
            s = s.substring(1, s.length() - 1).strip();
        }
        if (s.endsWith("CR")) {
            s = s.substring(0, s.length() - 2).strip();
        } else if (s.endsWith("DR")) {
            negative = !negative;
            s = s.substring(0, s.length() - 2).strip();
        }
        if (s.endsWith("-")) {
            negative = !negative;
            s = s.substring(0, s.length() - 1).strip();
        }
        if (s.startsWith("-")) {
            negative = !negative;
            s = s.substring(1).strip();
        } else if (s.startsWith("+")) {
            s = s.substring(1).strip();
        }
        if (decimalComma) {
            s = s.replace(" ", "").replace(".", "").replace(',', '.');
        } else {
            s = s.replace(" ", "").replace(",", "");
        }
        if (!s.matches("^\\d+(\\.\\d{1,4})?$|^\\.\\d{1,4}$")) {
            return null;
        }
        BigDecimal value = new BigDecimal(s).setScale(2, RoundingMode.HALF_EVEN);
        return negative ? value.negate() : value;
    }

    static String clean(String raw) {
        return raw == null ? "" : raw.replace("\uFEFF", "").strip();
    }

    private static Integer month(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        Integer m = MONTHS.get(w);
        return m != null ? m : w.length() > 3 ? MONTHS.get(w.substring(0, 3)) : null;
    }

    private static int fullYear(int y) {
        return y < 100 ? 2000 + y : y;
    }
}
