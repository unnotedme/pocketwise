package com.pocketwise.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.household.dto.HouseholdSummaryDtos.SplitMethod;
import com.pocketwise.household.service.ContributionCalculator;
import com.pocketwise.recurrence.Frequency;
import com.pocketwise.recurrence.Recurrence;
import com.pocketwise.recurrence.RecurrenceRule;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AllocationTest {

    static BigDecimal[] d(String... values) {
        return Arrays.stream(values).map(BigDecimal::new).toArray(BigDecimal[]::new);
    }

    static BigDecimal sum(BigDecimal[] parts) {
        return Arrays.stream(parts).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Test
    void allocatesProportionallyAndExactly() {
        assertThat(MoneyMath.allocate(new BigDecimal("100.00"), d("1", "1", "1")))
                .containsExactly(d("33.34", "33.33", "33.33"));
        assertThat(MoneyMath.allocate(new BigDecimal("1000.00"), d("3000", "1000"))).containsExactly(d("750.00", "250.00"));
        BigDecimal[] odd = MoneyMath.allocate(new BigDecimal("0.05"), d("1", "1", "1", "0"));
        assertThat(sum(odd)).isEqualByComparingTo("0.05");
        assertThat(odd[3]).isEqualByComparingTo("0");
    }

    @Test
    void largestRemainderWinsTheLeftoverCent() {
        // 10.00 × 2/3 = 6.666…, × 1/3 = 3.333… → the 0.67 remainder gets the cent.
        assertThat(MoneyMath.allocate(new BigDecimal("10.00"), d("1", "2"))).containsExactly(d("3.33", "6.67"));
    }

    @Test
    void rejectsUnusableWeights() {
        assertThatThrownBy(() -> MoneyMath.allocate(BigDecimal.TEN, d("0", "0"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> MoneyMath.allocate(BigDecimal.TEN, d("-1", "2"))).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource({
            "WEEKLY, 1, 100.00, 433.33",
            "WEEKLY, 2, 100.00, 216.67",
            "BIWEEKLY, 1, 2100.00, 4550.00",
            "TWICE_MONTHLY, 1, 1000.00, 2000.00",
            "MONTHLY, 1, 1450.00, 1450.00",
            "MONTHLY, 2, 100.00, 50.00",
            "QUARTERLY, 1, 300.00, 100.00",
            "ANNUALLY, 1, 1200.00, 100.00",
            "ONCE, 1, 500.00, 0.00",
            "IRREGULAR, 1, 500.00, 0.00"})
    void monthlyEquivalent(Frequency frequency, int interval, String amount, String expected) {
        RecurrenceRule rule = new RecurrenceRule(frequency, interval, LocalDate.of(2026, 1, 15), null, null, null);
        assertThat(Recurrence.monthlyEquivalent(rule, new BigDecimal(amount))).isEqualByComparingTo(expected);
    }

    static final UUID A = UUID.randomUUID();
    static final UUID B = UUID.randomUUID();
    static final List<ContributionCalculator.Member> MEMBERS =
            List.of(new ContributionCalculator.Member(A, "Alex"), new ContributionCalculator.Member(B, "Blair"));

    @Test
    void incomeSplitExplainsItselfAndNotesMissingIncome() {
        var r = ContributionCalculator.split(SplitMethod.INCOME, new BigDecimal("900.00"), MEMBERS,
                Map.of(A, new BigDecimal("4000.00")), "CAD", "net");
        assertThat(r.members()).extracting(m -> m.amount()).containsExactly("900.00", "0.00");
        assertThat(r.notes()).singleElement().asString().contains("Blair hasn't shared any net income");
    }

    @Test
    void fixedAmountsSetTheTotalAndNoteTheDifference() {
        var r = ContributionCalculator.split(SplitMethod.FIXED, new BigDecimal("1000.00"), MEMBERS,
                Map.of(A, new BigDecimal("700"), B, new BigDecimal("200")), "CAD", "net");
        assertThat(r.total()).isEqualByComparingTo("900.00");
        assertThat(r.members()).extracting(m -> m.percent()).containsExactly("77.78%", "22.22%");
        assertThat(r.notes()).singleElement().asString().contains("$100.00 less than $1,000.00");
    }

    @Test
    void percentagesMustAddUpToOneHundred() {
        assertThatThrownBy(() -> ContributionCalculator.split(SplitMethod.PERCENT, BigDecimal.TEN, MEMBERS,
                Map.of(A, new BigDecimal("50"), B, new BigDecimal("49.99")), "CAD", "net"))
                .isInstanceOf(ApiException.class).hasMessageContaining("add up to 100");
        var r = ContributionCalculator.split(SplitMethod.PERCENT, new BigDecimal("10.00"), MEMBERS,
                Map.of(A, new BigDecimal("33.33"), B, new BigDecimal("66.67")), "CAD", "net");
        assertThat(r.members()).extracting(m -> m.amount()).containsExactly("3.33", "6.67");
    }
}
