package com.pocketwise.forecast;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure day-by-day projection: a starting balance, dated money in and out, and an optional steady amount of
 * everyday spending per day. Events dated before today are counted today (they're overdue, not gone).
 */
public final class ForecastEngine {

    public enum EventType { BILL, INCOME, SAVINGS, LIKELY_BILL, PURCHASE }

    /** {@code amount} is signed: positive money in, negative money out. */
    public record Event(LocalDate date, EventType type, String label, BigDecimal amount, boolean overdue) {}

    public record Day(LocalDate date, BigDecimal balance, BigDecimal everyday, List<Event> events) {}

    public record Projection(List<Day> days, LocalDate lowestDate, BigDecimal lowestBalance, LocalDate firstBelowZero) {

        /** The lowest end-of-day balance on or after {@code from}, and its date. */
        public Day lowestFrom(LocalDate from) {
            return days.stream().filter(d -> !d.date().isBefore(from)).min(Comparator.comparing(Day::balance)
                    .thenComparing(Day::date)).orElse(days.getLast());
        }

        /** The lowest end-of-day balance up to and including {@code through}. */
        public Day lowestThrough(LocalDate through) {
            return days.stream().filter(d -> !d.date().isAfter(through)).min(Comparator.comparing(Day::balance)
                    .thenComparing(Day::date)).orElse(days.getFirst());
        }
    }

    private ForecastEngine() {}

    public static Projection project(BigDecimal start, LocalDate today, LocalDate end, List<Event> events,
            BigDecimal dailyEveryday) {
        Map<LocalDate, List<Event>> byDay = new TreeMap<>();
        for (Event e : events) {
            LocalDate d = e.date().isBefore(today) ? today : e.date();
            if (!d.isAfter(end)) {
                byDay.computeIfAbsent(d, k -> new ArrayList<>()).add(e);
            }
        }
        List<Day> days = new ArrayList<>();
        BigDecimal balance = start;
        LocalDate lowestDate = today;
        BigDecimal lowest = null;
        LocalDate belowZero = null;
        for (LocalDate d = today; !d.isAfter(end); d = d.plusDays(1)) {
            List<Event> todays = byDay.getOrDefault(d, List.of());
            for (Event e : todays) {
                balance = balance.add(e.amount());
            }
            // Today's everyday spending is partly in the balance already, so it starts tomorrow.
            BigDecimal everyday = d.equals(today) || dailyEveryday == null ? BigDecimal.ZERO : dailyEveryday;
            balance = balance.subtract(everyday);
            days.add(new Day(d, balance, everyday, List.copyOf(todays)));
            if (lowest == null || balance.compareTo(lowest) < 0) {
                lowest = balance;
                lowestDate = d;
            }
            if (belowZero == null && balance.signum() < 0) {
                belowZero = d;
            }
        }
        return new Projection(days, lowestDate, lowest, belowZero);
    }
}
