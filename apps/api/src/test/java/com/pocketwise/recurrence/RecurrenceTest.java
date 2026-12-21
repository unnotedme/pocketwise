package com.pocketwise.recurrence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class RecurrenceTest {

    static LocalDate d(String iso) {
        return LocalDate.parse(iso);
    }

    static List<LocalDate> dates(String... iso) {
        return java.util.Arrays.stream(iso).map(LocalDate::parse).toList();
    }

    @Nested
    class Weekly {
        @Test
        void everyWeekFromAnchor() {
            var rule = RecurrenceRule.of(Frequency.WEEKLY, d("2026-01-02"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-01-31")))
                    .isEqualTo(dates("2026-01-02", "2026-01-09", "2026-01-16", "2026-01-23", "2026-01-30"));
        }

        @Test
        void windowStartingMidCycleStaysAlignedToAnchor() {
            var rule = RecurrenceRule.of(Frequency.WEEKLY, d("2026-01-02"));
            assertThat(Recurrence.between(rule, d("2026-03-04"), d("2026-03-20")))
                    .isEqualTo(dates("2026-03-06", "2026-03-13", "2026-03-20"))
                    .allMatch(x -> x.getDayOfWeek() == DayOfWeek.FRIDAY);
        }

        @Test
        void intervalOfThreeWeeks() {
            var rule = new RecurrenceRule(Frequency.WEEKLY, 3, d("2026-01-05"), null, null, null);
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-02-28")))
                    .isEqualTo(dates("2026-01-05", "2026-01-26", "2026-02-16"));
        }

        @Test
        void neverBeforeAnchor() {
            var rule = RecurrenceRule.of(Frequency.WEEKLY, d("2026-06-01"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-05-31"))).isEmpty();
        }
    }

    @Nested
    class Biweekly {
        @Test
        void everyFourteenDaysAcrossYearBoundaryAndDstChange() {
            // DST in Atlantic Canada starts 2026-03-08; calendar-date math must be unaffected.
            var rule = RecurrenceRule.of(Frequency.BIWEEKLY, d("2025-12-26"));
            assertThat(Recurrence.between(rule, d("2026-02-25"), d("2026-03-25")))
                    .isEqualTo(dates("2026-03-06", "2026-03-20"));
        }

        @Test
        void twentySixOrTwentySevenPaydaysPerYear() {
            // 2026-01-01 + 26 x 14 days = 2026-12-31, so this schedule has 27 paydays in 2026.
            var rule = RecurrenceRule.of(Frequency.BIWEEKLY, d("2026-01-01"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-12-31"))).hasSize(27);
            assertThat(Recurrence.between(rule, d("2027-01-01"), d("2027-12-31"))).hasSize(26);
        }
    }

    @Nested
    class Monthly {
        @Test
        void endOfMonthClampsAndRecovers() {
            var rule = RecurrenceRule.of(Frequency.MONTHLY, d("2026-01-31"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-05-31")))
                    .isEqualTo(dates("2026-01-31", "2026-02-28", "2026-03-31", "2026-04-30", "2026-05-31"));
        }

        @Test
        void leapYearFebruary() {
            var rule = new RecurrenceRule(Frequency.MONTHLY, 1, d("2027-12-30"), 30, null, null);
            assertThat(Recurrence.between(rule, d("2028-02-01"), d("2028-03-31")))
                    .isEqualTo(dates("2028-02-29", "2028-03-30"));
        }

        @Test
        void explicitDayOfMonthAfterAnchor() {
            var rule = new RecurrenceRule(Frequency.MONTHLY, 1, d("2026-01-20"), 5, null, null);
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-03-31")))
                    .isEqualTo(dates("2026-02-05", "2026-03-05"));
        }

        @Test
        void everyTwoMonthsStaysOnAnchorParity() {
            var rule = new RecurrenceRule(Frequency.MONTHLY, 2, d("2026-01-15"), null, null, null);
            assertThat(Recurrence.between(rule, d("2026-02-01"), d("2026-07-31")))
                    .isEqualTo(dates("2026-03-15", "2026-05-15", "2026-07-15"));
        }

        @Test
        void endDateIsInclusive() {
            var rule = new RecurrenceRule(Frequency.MONTHLY, 1, d("2026-01-10"), null, null, d("2026-03-10"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-12-31")))
                    .isEqualTo(dates("2026-01-10", "2026-02-10", "2026-03-10"));
        }

        @Test
        void farFutureWindowIsComputedDirectly() {
            var rule = RecurrenceRule.of(Frequency.MONTHLY, d("2026-01-31"));
            assertThat(Recurrence.between(rule, d("2124-02-01"), d("2124-02-29"))).isEqualTo(dates("2124-02-29"));
        }
    }

    @Nested
    class QuarterlyAndAnnual {
        @Test
        void quarterlyClampsEachQuarter() {
            var rule = RecurrenceRule.of(Frequency.QUARTERLY, d("2025-11-30"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-12-31")))
                    .isEqualTo(dates("2026-02-28", "2026-05-30", "2026-08-30", "2026-11-30"));
        }

        @Test
        void annualLeapDayFallsBackToFebruary28() {
            var rule = RecurrenceRule.of(Frequency.ANNUALLY, d("2024-02-29"));
            assertThat(Recurrence.between(rule, d("2024-01-01"), d("2028-12-31")))
                    .isEqualTo(dates("2024-02-29", "2025-02-28", "2026-02-28", "2027-02-28", "2028-02-29"));
        }
    }

    @Nested
    class TwiceMonthly {
        @Test
        void defaultsToFifteenthAndLastDay() {
            var rule = RecurrenceRule.of(Frequency.TWICE_MONTHLY, d("2026-01-01"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-03-31")))
                    .isEqualTo(dates("2026-01-15", "2026-01-31", "2026-02-15", "2026-02-28", "2026-03-15", "2026-03-31"));
        }

        @Test
        void customDaysAndCollapsingInShortMonths() {
            var rule = new RecurrenceRule(Frequency.TWICE_MONTHLY, 1, d("2026-01-01"), 29, 31, null);
            assertThat(Recurrence.between(rule, d("2026-02-01"), d("2026-02-28"))).isEqualTo(dates("2026-02-28"));
            assertThat(Recurrence.between(rule, d("2028-02-01"), d("2028-02-29"))).isEqualTo(dates("2028-02-29"));
            assertThat(Recurrence.between(rule, d("2026-03-01"), d("2026-03-31"))).isEqualTo(dates("2026-03-29", "2026-03-31"));
        }

        @Test
        void startsOnAnchor() {
            var rule = new RecurrenceRule(Frequency.TWICE_MONTHLY, 1, d("2026-01-20"), 1, 15, null);
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2026-02-28")))
                    .isEqualTo(dates("2026-02-01", "2026-02-15"));
        }
    }

    @Nested
    class OnceAndIrregular {
        @Test
        void onceReturnsAnchorOnlyInsideWindow() {
            var rule = RecurrenceRule.once(d("2026-04-01"));
            assertThat(Recurrence.between(rule, d("2026-03-01"), d("2026-04-30"))).isEqualTo(dates("2026-04-01"));
            assertThat(Recurrence.between(rule, d("2026-05-01"), d("2026-05-31"))).isEmpty();
        }

        @Test
        void irregularNeverGenerates() {
            var rule = RecurrenceRule.of(Frequency.IRREGULAR, d("2026-01-01"));
            assertThat(Recurrence.between(rule, d("2026-01-01"), d("2030-01-01"))).isEmpty();
            assertThat(Recurrence.nextOnOrAfter(rule, d("2026-01-01"))).isNull();
        }
    }

    @Nested
    class Helpers {
        @Test
        void nextOnOrAfterIncludesTheDayItself() {
            var rule = RecurrenceRule.of(Frequency.BIWEEKLY, d("2026-01-02"));
            assertThat(Recurrence.nextOnOrAfter(rule, d("2026-01-16"))).isEqualTo(d("2026-01-16"));
            assertThat(Recurrence.nextOnOrAfter(rule, d("2026-01-17"))).isEqualTo(d("2026-01-30"));
        }

        @Test
        void resultsAreCapped() {
            var rule = RecurrenceRule.of(Frequency.WEEKLY, d("2000-01-01"));
            assertThat(Recurrence.between(rule, d("2000-01-01"), d("2100-01-01"))).hasSize(Recurrence.MAX_RESULTS);
        }

        @Test
        void emptyWhenWindowInverted() {
            var rule = RecurrenceRule.of(Frequency.WEEKLY, d("2026-01-01"));
            assertThat(Recurrence.between(rule, d("2026-02-01"), d("2026-01-01"))).isEmpty();
        }
    }

    @Nested
    class Validation {
        @Test
        void rejectsBadCombinations() {
            assertThatThrownBy(() -> new RecurrenceRule(Frequency.MONTHLY, 0, d("2026-01-01"), null, null, null))
                    .hasMessageContaining("interval");
            assertThatThrownBy(() -> new RecurrenceRule(Frequency.MONTHLY, 1, d("2026-01-01"), 32, null, null))
                    .hasMessageContaining("day of month");
            assertThatThrownBy(() -> new RecurrenceRule(Frequency.TWICE_MONTHLY, 1, d("2026-01-01"), 20, 10, null))
                    .hasMessageContaining("after the first");
            assertThatThrownBy(() -> new RecurrenceRule(Frequency.MONTHLY, 1, d("2026-01-01"), null, 20, null))
                    .hasMessageContaining("twice-monthly");
            assertThatThrownBy(() -> new RecurrenceRule(Frequency.WEEKLY, 1, d("2026-02-01"), null, null, d("2026-01-01")))
                    .hasMessageContaining("end date");
            assertThatThrownBy(() -> new RecurrenceRule(null, 1, d("2026-01-01"), null, null, null))
                    .hasMessageContaining("frequency");
        }

        @Test
        void normalizesIrrelevantFields() {
            var weekly = new RecurrenceRule(Frequency.WEEKLY, 1, d("2026-01-01"), 10, null, null);
            assertThat(weekly.dayOfMonth()).isNull();
            var monthly = RecurrenceRule.of(Frequency.MONTHLY, d("2026-01-17"));
            assertThat(monthly.dayOfMonth()).isEqualTo(17);
        }
    }
}
