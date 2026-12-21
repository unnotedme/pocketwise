package com.pocketwise.recurrence;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure occurrence generator. Given a rule and an inclusive date window, returns every scheduled
 * date in ascending order. Never returns dates before the anchor or after the rule's end date.
 *
 * <p>Month-based rules are computed from the anchor month each time (never by repeatedly adding
 * months to the previous result), so a 31st that clamps to Feb 28 returns to the 31st in March.
 */
public final class Recurrence {

    /** Hard cap protecting callers from unbounded windows. */
    public static final int MAX_RESULTS = 1_000;

    private Recurrence() {}

    public static List<LocalDate> between(RecurrenceRule rule, LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new IllegalArgumentException("window bounds are required");
        }
        List<LocalDate> out = new ArrayList<>();
        LocalDate start = max(from, rule.anchorDate());
        LocalDate end = rule.endDate() == null ? to : min(to, rule.endDate());
        if (end.isBefore(start)) {
            return out;
        }
        switch (rule.frequency()) {
            case IRREGULAR -> { }
            case ONCE -> addIfInside(out, rule.anchorDate(), start, end);
            case WEEKLY -> everyNDays(out, rule.anchorDate(), 7L * rule.interval(), start, end);
            case BIWEEKLY -> everyNDays(out, rule.anchorDate(), 14L * rule.interval(), start, end);
            case MONTHLY -> monthly(out, rule, rule.interval(), start, end);
            case QUARTERLY -> monthly(out, rule, 3 * rule.interval(), start, end);
            case ANNUALLY -> monthly(out, rule, 12 * rule.interval(), start, end);
            case TWICE_MONTHLY -> twiceMonthly(out, rule, start, end);
        }
        return out;
    }

    /** First occurrence on or after {@code date}, or null if the schedule has ended. Searches up to 5 years. */
    public static LocalDate nextOnOrAfter(RecurrenceRule rule, LocalDate date) {
        List<LocalDate> dates = between(rule, date, date.plusYears(5));
        return dates.isEmpty() ? null : dates.getFirst();
    }

    private static void everyNDays(List<LocalDate> out, LocalDate anchor, long step, LocalDate start, LocalDate end) {
        long offset = ChronoUnit.DAYS.between(anchor, start);
        long k = Math.max(0, Math.ceilDiv(offset, step));
        for (LocalDate d = anchor.plusDays(k * step); !d.isAfter(end) && out.size() < MAX_RESULTS; d = d.plusDays(step)) {
            out.add(d);
        }
    }

    private static void monthly(List<LocalDate> out, RecurrenceRule rule, int stepMonths, LocalDate start, LocalDate end) {
        YearMonth anchorMonth = YearMonth.from(rule.anchorDate());
        long offset = ChronoUnit.MONTHS.between(anchorMonth, YearMonth.from(start));
        long k = Math.max(0, Math.floorDiv(offset, stepMonths));
        while (out.size() < MAX_RESULTS) {
            YearMonth month = anchorMonth.plusMonths(k * stepMonths);
            if (month.atDay(1).isAfter(end)) {
                break;
            }
            addIfInside(out, clamp(month, rule.dayOfMonth()), start, end);
            k++;
        }
    }

    private static void twiceMonthly(List<LocalDate> out, RecurrenceRule rule, LocalDate start, LocalDate end) {
        YearMonth month = YearMonth.from(start);
        while (!month.atDay(1).isAfter(end) && out.size() < MAX_RESULTS) {
            addIfInside(out, clamp(month, rule.dayOfMonth()), start, end);
            LocalDate second = clamp(month, rule.secondDayOfMonth());
            // In short months both days can clamp to the same date (e.g. 29th and 31st in February).
            if (out.isEmpty() || !out.getLast().equals(second)) {
                addIfInside(out, second, start, end);
            }
            month = month.plusMonths(1);
        }
    }

    static LocalDate clamp(YearMonth month, int day) {
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }

    private static void addIfInside(List<LocalDate> out, LocalDate d, LocalDate start, LocalDate end) {
        if (!d.isBefore(start) && !d.isAfter(end) && out.size() < MAX_RESULTS) {
            out.add(d);
        }
    }

    private static LocalDate max(LocalDate a, LocalDate b) {
        return a.isAfter(b) ? a : b;
    }

    private static LocalDate min(LocalDate a, LocalDate b) {
        return a.isBefore(b) ? a : b;
    }

    /**
     * The average amount per month of something that recurs on {@code rule}: occurrences per year ÷ 12
     * × amount, rounded to cents. ONCE and IRREGULAR have no regular monthly cost (zero).
     */
    public static java.math.BigDecimal monthlyEquivalent(RecurrenceRule rule, java.math.BigDecimal amount) {
        int n = rule.interval();
        java.math.BigDecimal perYear = switch (rule.frequency()) {
            case WEEKLY -> java.math.BigDecimal.valueOf(52);
            case BIWEEKLY -> java.math.BigDecimal.valueOf(26);
            case TWICE_MONTHLY -> java.math.BigDecimal.valueOf(24);
            case MONTHLY -> java.math.BigDecimal.valueOf(12);
            case QUARTERLY -> java.math.BigDecimal.valueOf(4);
            case ANNUALLY -> java.math.BigDecimal.ONE;
            case ONCE, IRREGULAR -> java.math.BigDecimal.ZERO;
        };
        int divisor = rule.frequency() == Frequency.TWICE_MONTHLY ? 12 : 12 * n;
        return amount.multiply(perYear).divide(java.math.BigDecimal.valueOf(divisor), 2, java.math.RoundingMode.HALF_EVEN);
    }
}
