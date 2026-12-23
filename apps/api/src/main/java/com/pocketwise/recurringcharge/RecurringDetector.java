package com.pocketwise.recurringcharge;

import com.pocketwise.recurrence.Frequency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Finds charges that repeat on a schedule (subscriptions, phone plans, rent paid by hand) in a person's
 * spending. Pure: give it the transactions, get suggestions back. A pattern needs at least three charges
 * (two for yearly ones) at steady intervals, amounts that don't swing wildly, and a recent charge.
 */
public final class RecurringDetector {

    public record Charge(UUID id, LocalDate date, BigDecimal amount, String description, UUID categoryId) {}

    public record Suggestion(String merchantKey, String name, Frequency frequency, BigDecimal typicalAmount,
            boolean amountVaries, LocalDate lastDate, LocalDate nextDate, int count, UUID categoryId,
            BigDecimal monthlyEstimate, List<UUID> transactionIds) {}

    private record Band(Frequency frequency, int min, int max, int minCount) {}

    private static final List<Band> BANDS = List.of(
            new Band(Frequency.WEEKLY, 6, 8, 3),
            new Band(Frequency.BIWEEKLY, 13, 16, 3),
            new Band(Frequency.MONTHLY, 26, 35, 3),
            new Band(Frequency.QUARTERLY, 84, 98, 3),
            new Band(Frequency.ANNUALLY, 350, 380, 2));

    private static final Set<String> NOISE = Set.of("pos", "purchase", "debit", "card", "visa", "mastercard", "interac",
            "payment", "pymt", "pmt", "preauthorized", "pre", "authorized", "auth", "pad", "dn", "cw", "sq", "tst", "www",
            "com", "ca", "inc", "ltd", "the", "and", "recurring", "autopay", "online", "bill", "retail", "store", "e",
            "mb", "fpos", "opos", "apos", "ach", "eft", "of", "to", "from");

    private RecurringDetector() {}

    /** A merchant identity that survives store numbers, dates and payment-network prefixes. Empty if none. */
    public static String merchantKey(String description) {
        if (description == null) {
            return "";
        }
        String words = description.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]+", " ").strip();
        List<String> kept = new ArrayList<>();
        for (String w : words.split(" ")) {
            if (w.length() >= 2 && !NOISE.contains(w)) {
                kept.add(w);
            }
            if (kept.size() == 3) {
                break;
            }
        }
        String key = String.join(" ", kept);
        return key.length() > 100 ? key.substring(0, 100) : key;
    }

    /**
     * @param excludedKeys merchant keys to leave out (dismissed suggestions)
     * @param billNames    names of existing bills; merchants that match one are already covered
     */
    public static List<Suggestion> detect(Collection<Charge> charges, LocalDate today, Set<String> excludedKeys,
            Collection<String> billNames) {
        List<String> billKeys = billNames.stream().map(RecurringDetector::merchantKey).filter(k -> !k.isEmpty()).toList();
        Map<String, List<Charge>> groups = new LinkedHashMap<>();
        for (Charge c : charges) {
            String key = merchantKey(c.description());
            if (!key.isEmpty() && !excludedKeys.contains(key)) {
                groups.computeIfAbsent(key, k -> new ArrayList<>()).add(c);
            }
        }
        List<Suggestion> out = new ArrayList<>();
        groups.forEach((key, list) -> {
            if (billKeys.stream().anyMatch(b -> sameMerchant(b, key))) {
                return;
            }
            Suggestion s = analyse(key, list, today);
            if (s != null) {
                out.add(s);
            }
        });
        out.sort(Comparator.comparing(Suggestion::monthlyEstimate).reversed().thenComparing(Suggestion::name));
        return out;
    }

    static boolean sameMerchant(String billKey, String key) {
        String a = billKey.split(" ")[0];
        String b = key.split(" ")[0];
        return billKey.equals(key) || (a.length() >= 4 && a.equals(b)) || key.startsWith(billKey + " ")
                || billKey.startsWith(key + " ");
    }

    private static Suggestion analyse(String key, List<Charge> list, LocalDate today) {
        // One charge per day (a same-day split purchase is one charge for scheduling purposes).
        Map<LocalDate, Charge> byDay = new HashMap<>();
        for (Charge c : list) {
            byDay.merge(c.date(), c, (a, b) -> new Charge(a.id(), a.date(), a.amount().add(b.amount()), a.description(),
                    a.categoryId()));
        }
        List<Charge> sorted = byDay.values().stream().sorted(Comparator.comparing(Charge::date)).toList();
        if (sorted.size() < 2) {
            return null;
        }
        List<Long> gaps = new ArrayList<>();
        for (int i = 1; i < sorted.size(); i++) {
            gaps.add(ChronoUnit.DAYS.between(sorted.get(i - 1).date(), sorted.get(i).date()));
        }
        long median = median(gaps);
        Band band = BANDS.stream().filter(b -> median >= b.min() && median <= b.max()).findFirst().orElse(null);
        if (band == null || sorted.size() < band.minCount()) {
            return null;
        }
        long inBand = gaps.stream().filter(g -> g >= band.min() && g <= band.max()).count();
        int allowedOutliers = gaps.size() >= 4 ? 1 : 0;
        if (gaps.size() - inBand > allowedOutliers) {
            return null;
        }
        LocalDate last = sorted.getLast().date();
        long expectedGap = band.frequency() == Frequency.MONTHLY ? 31 : band.max();
        if (ChronoUnit.DAYS.between(last, today) > expectedGap + Math.max(7, expectedGap / 2)) {
            return null; // stopped
        }

        List<BigDecimal> recent = sorted.subList(Math.max(0, sorted.size() - 3), sorted.size()).stream()
                .map(Charge::amount).toList();
        BigDecimal typical = medianAmount(recent);
        BigDecimal min = sorted.stream().map(Charge::amount).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal max = sorted.stream().map(Charge::amount).max(BigDecimal::compareTo).orElseThrow();
        if (min.signum() <= 0 || max.divide(min, 4, RoundingMode.HALF_EVEN).compareTo(BigDecimal.valueOf(2)) > 0) {
            return null; // amounts too different to be one bill
        }
        if ((band.frequency() == Frequency.WEEKLY || band.frequency() == Frequency.BIWEEKLY) && sorted.stream()
                .anyMatch(c -> c.amount().subtract(typical).abs().compareTo(typical.multiply(new BigDecimal("0.10"))) > 0)) {
            return null; // weekly shopping trips vary; a weekly bill doesn't
        }
        boolean varies = sorted.stream().anyMatch(c -> c.amount().subtract(typical).abs()
                .compareTo(typical.multiply(new BigDecimal("0.05"))) > 0);

        LocalDate next = switch (band.frequency()) {
            case WEEKLY -> last.plusWeeks(1);
            case BIWEEKLY -> last.plusWeeks(2);
            case MONTHLY -> last.plusMonths(1);
            case QUARTERLY -> last.plusMonths(3);
            default -> last.plusYears(1);
        };
        while (next.isBefore(today)) {
            next = switch (band.frequency()) {
                case WEEKLY -> next.plusWeeks(1);
                case BIWEEKLY -> next.plusWeeks(2);
                case MONTHLY -> next.plusMonths(1);
                case QUARTERLY -> next.plusMonths(3);
                default -> next.plusYears(1);
            };
        }
        BigDecimal monthly = switch (band.frequency()) {
            case WEEKLY -> typical.multiply(BigDecimal.valueOf(52)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_EVEN);
            case BIWEEKLY -> typical.multiply(BigDecimal.valueOf(26)).divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_EVEN);
            case MONTHLY -> typical;
            case QUARTERLY -> typical.divide(BigDecimal.valueOf(3), 2, RoundingMode.HALF_EVEN);
            default -> typical.divide(BigDecimal.valueOf(12), 2, RoundingMode.HALF_EVEN);
        };
        UUID category = list.stream().filter(c -> c.categoryId() != null)
                .collect(Collectors.groupingBy(Charge::categoryId, Collectors.counting())).entrySet().stream()
                .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(null);
        return new Suggestion(key, displayName(sorted.getLast().description(), key), band.frequency(),
                typical.setScale(2, RoundingMode.HALF_EVEN), varies, last, next, sorted.size(), category,
                monthly.setScale(2, RoundingMode.HALF_EVEN),
                list.stream().sorted(Comparator.comparing(Charge::date).reversed()).map(Charge::id).toList());
    }

    /** "NETFLIX.COM 866-579" → "Netflix"; falls back to the merchant key in title case. */
    static String displayName(String description, String key) {
        String name = key.isEmpty() ? description : key;
        return java.util.Arrays.stream(name.split(" ")).filter(w -> !w.isEmpty())
                .map(w -> w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1)).collect(Collectors.joining(" "));
    }

    private static long median(List<Long> values) {
        List<Long> s = values.stream().sorted().toList();
        return s.get(s.size() / 2);
    }

    private static BigDecimal medianAmount(List<BigDecimal> values) {
        List<BigDecimal> s = values.stream().sorted().toList();
        return s.size() % 2 == 1 ? s.get(s.size() / 2)
                : s.get(s.size() / 2 - 1).add(s.get(s.size() / 2)).divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_EVEN);
    }
}
