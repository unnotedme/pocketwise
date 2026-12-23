package com.pocketwise.moneytools;

import static org.assertj.core.api.Assertions.assertThat;

import com.pocketwise.recurrence.Frequency;
import com.pocketwise.recurringcharge.RecurringDetector;
import com.pocketwise.recurringcharge.RecurringDetector.Charge;
import com.pocketwise.recurringcharge.RecurringDetector.Suggestion;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RecurringDetectorTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 21);

    static Charge c(LocalDate date, String amount, String description) {
        return new Charge(UUID.randomUUID(), date, new BigDecimal(amount), description, null);
    }

    static List<Charge> monthly(String description, String amount, int months, int dayOfMonth) {
        List<Charge> out = new ArrayList<>();
        for (int i = months; i >= 1; i--) {
            LocalDate d = TODAY.withDayOfMonth(Math.min(dayOfMonth, 28)).minusMonths(i - 1);
            out.add(c(d.isAfter(TODAY) ? d.minusMonths(1) : d, amount, description));
        }
        return out;
    }

    @Test
    void merchantKeysIgnoreStoreNumbersPrefixesAndPunctuation() {
        assertThat(RecurringDetector.merchantKey("NETFLIX.COM 866-579-7172")).isEqualTo("netflix");
        assertThat(RecurringDetector.merchantKey("POS PURCHASE SPOTIFY P1A2B3 STOCKHOLM")).isEqualTo("spotify stockholm");
        assertThat(RecurringDetector.merchantKey("Pre-authorized debit BELL CANADA #1234")).isEqualTo("bell canada");
        assertThat(RecurringDetector.merchantKey("12345 #99")).isEmpty();
    }

    @Test
    void findsMonthlySubscriptionsWithNextDateAndMonthlyCost() {
        List<Charge> charges = new ArrayList<>(monthly("NETFLIX.COM 866", "16.99", 5, 14));
        charges.addAll(monthly("Rent e-transfer to landlord", "1450.00", 4, 1));
        List<Suggestion> found = RecurringDetector.detect(charges, TODAY, Set.of(), List.of());
        assertThat(found).extracting(Suggestion::name).containsExactly("Rent Transfer Landlord", "Netflix");
        Suggestion netflix = found.get(1);
        assertThat(netflix.frequency()).isEqualTo(Frequency.MONTHLY);
        assertThat(netflix.typicalAmount()).isEqualByComparingTo("16.99");
        assertThat(netflix.amountVaries()).isFalse();
        assertThat(netflix.nextDate()).isEqualTo(LocalDate.of(2027, 1, 14));
        assertThat(netflix.count()).isEqualTo(5);
        assertThat(netflix.monthlyEstimate()).isEqualByComparingTo("16.99");
    }

    @Test
    void utilityBillsMayVaryButShoppingDoesNotCount() {
        List<Charge> charges = new ArrayList<>();
        String[] power = {"84.12", "97.40", "120.55", "76.00"};
        for (int i = 0; i < power.length; i++) {
            charges.add(c(TODAY.minusMonths(power.length - i).withDayOfMonth(21), power[i], "NS POWER"));
        }
        // Weekly groceries with changing totals are shopping, not a bill.
        String[] groceries = {"82.10", "64.33", "120.90", "71.45", "95.00"};
        for (int i = 0; i < groceries.length; i++) {
            charges.add(c(TODAY.minusWeeks(groceries.length - i), groceries[i], "SOBEYS #432"));
        }
        // Coffee every few days has no schedule.
        for (int i = 1; i < 30; i += 3) {
            charges.add(c(TODAY.minusDays(i), "3.45", "TIM HORTONS"));
        }
        List<Suggestion> found = RecurringDetector.detect(charges, TODAY, Set.of(), List.of());
        assertThat(found).singleElement().satisfies(s -> {
            assertThat(s.name()).isEqualTo("Ns Power");
            assertThat(s.amountVaries()).isTrue();
        });
    }

    @Test
    void weeklyBiweeklyYearlyAndStoppedCharges() {
        List<Charge> charges = new ArrayList<>();
        for (int i = 4; i >= 1; i--) charges.add(c(TODAY.minusWeeks(i), "25.00", "Dance class"));
        for (int i = 4; i >= 1; i--) charges.add(c(TODAY.minusWeeks(2L * i), "60.00", "Cleaner"));
        charges.add(c(TODAY.minusYears(1).minusDays(20), "139.00", "Amazon Prime"));
        charges.add(c(TODAY.minusDays(20), "139.00", "Amazon Prime"));
        // A subscription cancelled five months ago.
        for (int i = 9; i >= 5; i--) charges.add(c(TODAY.minusMonths(i), "11.99", "Old streaming"));
        List<Suggestion> found = RecurringDetector.detect(charges, TODAY, Set.of(), List.of());
        assertThat(found).extracting(Suggestion::name, Suggestion::frequency).containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("Cleaner", Frequency.BIWEEKLY),
                org.assertj.core.groups.Tuple.tuple("Dance Class", Frequency.WEEKLY),
                org.assertj.core.groups.Tuple.tuple("Amazon Prime", Frequency.ANNUALLY));
        Suggestion prime = found.stream().filter(s -> s.name().equals("Amazon Prime")).findFirst().orElseThrow();
        assertThat(prime.monthlyEstimate()).isEqualByComparingTo("11.58");
    }

    @Test
    void dismissedMerchantsAndExistingBillsAreLeftOut() {
        List<Charge> charges = new ArrayList<>(monthly("NETFLIX.COM", "16.99", 4, 14));
        charges.addAll(monthly("BELL CANADA PAD", "55.00", 4, 23));
        assertThat(RecurringDetector.detect(charges, TODAY, Set.of("netflix"), List.of("Bell phone plan"))).isEmpty();
    }
}
