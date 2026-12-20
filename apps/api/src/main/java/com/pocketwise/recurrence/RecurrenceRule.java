package com.pocketwise.recurrence;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Immutable description of a schedule. Dates are calendar dates in the owner's timezone, so no
 * DST or instant arithmetic is involved.
 *
 * <ul>
 *   <li>{@code interval}: repeat every N units (weeks for WEEKLY/BIWEEKLY, months for MONTHLY…). BIWEEKLY
 *       with interval 1 is every 14 days.
 *   <li>{@code dayOfMonth}: for monthly-style rules, the target day (1–31). Days past the end of a
 *       month clamp to its last day, so 31 means "last day of the month". Defaults to the anchor's day.
 *   <li>{@code secondDayOfMonth}: TWICE_MONTHLY only; must be after {@code dayOfMonth}.
 *   <li>{@code endDate}: inclusive; null means open-ended.
 * </ul>
 */
public record RecurrenceRule(
        Frequency frequency,
        int interval,
        LocalDate anchorDate,
        Integer dayOfMonth,
        Integer secondDayOfMonth,
        LocalDate endDate) {

    public static final int MAX_INTERVAL = 12;
    public static final int LAST_DAY = 31;
    public static final LocalDate EARLIEST_START = LocalDate.of(2000, 1, 1);
    public static final LocalDate LATEST_START = LocalDate.of(2100, 12, 31);

    public RecurrenceRule {
        List<String> problems = problems(frequency, interval, anchorDate, dayOfMonth, secondDayOfMonth, endDate);
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException(String.join("; ", problems));
        }
        if (frequency == Frequency.TWICE_MONTHLY) {
            dayOfMonth = dayOfMonth == null ? 15 : dayOfMonth;
            secondDayOfMonth = secondDayOfMonth == null ? LAST_DAY : secondDayOfMonth;
        } else if (isMonthBased(frequency)) {
            dayOfMonth = dayOfMonth == null ? anchorDate.getDayOfMonth() : dayOfMonth;
            secondDayOfMonth = null;
        } else {
            dayOfMonth = null;
            secondDayOfMonth = null;
        }
    }

    public static RecurrenceRule once(LocalDate date) {
        return new RecurrenceRule(Frequency.ONCE, 1, date, null, null, null);
    }

    public static RecurrenceRule of(Frequency frequency, LocalDate anchor) {
        return new RecurrenceRule(frequency, 1, anchor, null, null, null);
    }

    /** Validation messages for user input; empty when the combination is valid. */
    public static List<String> problems(Frequency frequency, int interval, LocalDate anchorDate, Integer dayOfMonth,
            Integer secondDayOfMonth, LocalDate endDate) {
        List<String> problems = new ArrayList<>();
        if (frequency == null) {
            problems.add("frequency is required");
            return problems;
        }
        if (anchorDate == null) {
            problems.add("start date is required");
        } else if (anchorDate.isBefore(EARLIEST_START) || anchorDate.isAfter(LATEST_START)) {
            problems.add("start date must be between 2000 and 2100");
        }
        if (interval < 1 || interval > MAX_INTERVAL) {
            problems.add("interval must be between 1 and " + MAX_INTERVAL);
        }
        if (dayOfMonth != null && (dayOfMonth < 1 || dayOfMonth > LAST_DAY)) {
            problems.add("day of month must be between 1 and 31");
        }
        if (secondDayOfMonth != null) {
            if (frequency != Frequency.TWICE_MONTHLY) {
                problems.add("second day of month only applies to twice-monthly schedules");
            } else if (secondDayOfMonth < 1 || secondDayOfMonth > LAST_DAY) {
                problems.add("second day of month must be between 1 and 31");
            }
        }
        if (frequency == Frequency.TWICE_MONTHLY) {
            int first = dayOfMonth == null ? 15 : dayOfMonth;
            int second = secondDayOfMonth == null ? LAST_DAY : secondDayOfMonth;
            if (second <= first) {
                problems.add("second day of month must be after the first");
            }
        }
        if (anchorDate != null && endDate != null && endDate.isBefore(anchorDate)) {
            problems.add("end date must be on or after the start date");
        }
        return problems;
    }

    static boolean isMonthBased(Frequency f) {
        return f == Frequency.MONTHLY || f == Frequency.QUARTERLY || f == Frequency.ANNUALLY
                || f == Frequency.TWICE_MONTHLY;
    }
}
