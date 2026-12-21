package com.pocketwise.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Monetary arithmetic helpers. All money is {@link BigDecimal} with scale 2 and banker's rounding,
 * matching the NUMERIC(19,2) columns. Never use double/float for money.
 */
public final class MoneyMath {

    public static final int SCALE = 2;
    public static final RoundingMode ROUNDING = RoundingMode.HALF_EVEN;

    private MoneyMath() {}

    public static BigDecimal normalize(BigDecimal amount) {
        if (amount == null) {
            throw new IllegalArgumentException("amount must not be null");
        }
        return amount.setScale(SCALE, ROUNDING);
    }

    /** Wire format: plain decimal string with exactly two decimals, e.g. "12.30". */
    public static String format(BigDecimal amount) {
        return amount == null ? null : normalize(amount).toPlainString();
    }

    /** Parses a decimal string strictly (no exponent notation, at most 2 decimals). */
    public static BigDecimal parse(String value) {
        if (value == null || !value.matches("-?\\d{1,17}(\\.\\d{1,2})?")) {
            throw new IllegalArgumentException("Invalid money amount");
        }
        return new BigDecimal(value).setScale(SCALE, ROUNDING);
    }

    /**
     * Splits {@code total} into {@code parts} amounts that differ by at most one cent and always sum
     * exactly to the total. Remainder cents go to the first parts.
     */
    public static BigDecimal[] splitEvenly(BigDecimal total, int parts) {
        if (parts <= 0) {
            throw new IllegalArgumentException("parts must be positive");
        }
        long cents = normalize(total).movePointRight(SCALE).longValueExact();
        long base = cents / parts;
        long remainder = cents % parts;
        BigDecimal[] result = new BigDecimal[parts];
        for (int i = 0; i < parts; i++) {
            long share = base + (i < Math.abs(remainder) ? Long.signum(remainder) : 0);
            result[i] = BigDecimal.valueOf(share, SCALE);
        }
        return result;
    }

    /**
     * Splits {@code total} in proportion to non-negative {@code weights} (largest-remainder method): each
     * part is rounded down to the cent, then leftover cents go to the parts with the largest remainders
     * (earlier parts win ties). The parts always sum exactly to the total.
     */
    public static BigDecimal[] allocate(BigDecimal total, BigDecimal[] weights) {
        BigDecimal weightSum = java.util.Arrays.stream(weights).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (weights.length == 0 || weightSum.signum() <= 0
                || java.util.Arrays.stream(weights).anyMatch(w -> w.signum() < 0)) {
            throw new IllegalArgumentException("weights must be non-negative with a positive sum");
        }
        long cents = normalize(total).movePointRight(SCALE).longValueExact();
        if (cents < 0) {
            throw new IllegalArgumentException("total must not be negative");
        }
        long[] parts = new long[weights.length];
        BigDecimal[] remainders = new BigDecimal[weights.length];
        long assigned = 0;
        for (int i = 0; i < weights.length; i++) {
            BigDecimal exact = BigDecimal.valueOf(cents).multiply(weights[i]).divide(weightSum, 10, RoundingMode.DOWN);
            parts[i] = exact.setScale(0, RoundingMode.DOWN).longValueExact();
            remainders[i] = exact.subtract(BigDecimal.valueOf(parts[i]));
            assigned += parts[i];
        }
        Integer[] order = new Integer[weights.length];
        for (int i = 0; i < order.length; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> {
            int c = remainders[b].compareTo(remainders[a]);
            return c != 0 ? c : Integer.compare(a, b);
        });
        for (int k = 0; assigned < cents; k = (k + 1) % order.length) {
            parts[order[k]]++;
            assigned++;
        }
        BigDecimal[] result = new BigDecimal[weights.length];
        for (int i = 0; i < parts.length; i++) {
            result[i] = BigDecimal.valueOf(parts[i], SCALE);
        }
        return result;
    }
}
