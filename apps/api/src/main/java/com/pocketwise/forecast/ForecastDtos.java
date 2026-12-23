package com.pocketwise.forecast;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.forecast.ForecastEngine.EventType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;

public final class ForecastDtos {

    private ForecastDtos() {}

    /** {@code amount} is signed (money in positive). {@code overdue}: due before today, counted today. */
    public record EventDto(EventType type, String label, String amount, boolean overdue) {}

    /** {@code balance}: projected at the end of the day. {@code everyday}: estimated everyday spending that day. */
    public record DayDto(LocalDate date, String balance, String everyday, List<EventDto> events) {}

    /**
     * {@code available} is false when no account counts toward available to spend (then nothing else is set).
     * {@code everydayPerDay} is null when there's under two weeks of history or it was left out.
     */
    public record ForecastResponse(boolean available, LocalDate today, String currency, String startingBalance,
            int accountCount, String everydayPerDay, boolean includesEveryday, String lowestBalance, LocalDate lowestDate,
            LocalDate firstBelowZero, LocalDate nextPayday, String lowestBeforePayday, LocalDate lowestBeforePaydayDate,
            List<DayDto> days) {

        static ForecastResponse unavailable(LocalDate today, String currency) {
            return new ForecastResponse(false, today, currency, null, 0, null, false, null, null, null, null, null, null,
                    List.of());
        }
    }

    public record AffordRequest(
            @NotNull @MoneyAmount String amount,
            LocalDate date,
            @Size(max = 80) String description,
            Boolean includeEveryday) {}

    /**
     * COMFORTABLE: the balance stays above a small cushion (a week of everyday spending, at least $100).
     * TIGHT: it stays above zero, but only just. ONLY_BY_PAUSING_SAVINGS: it fits only if planned savings wait.
     * SHORT: the balance would go below zero ({@code shortfall}, first on {@code firstBelowZero}).
     */
    public enum Verdict { COMFORTABLE, TIGHT, ONLY_BY_PAUSING_SAVINGS, SHORT }

    /**
     * {@code availableAfter} is set when the purchase falls before the next payday (it then comes out of available to
     * spend). {@code betterDate}: a later payday on which the purchase would be comfortable, if there is one.
     */
    public record AffordResponse(Verdict verdict, String amount, LocalDate date, String description, String currency,
            String lowestWithout, LocalDate lowestWithoutDate, String lowestWith, LocalDate lowestWithDate,
            LocalDate firstBelowZero, String shortfall, String cushion, String availableToSpend, String availableAfter,
            LocalDate nextPayday, LocalDate betterDate, String everydayPerDay) {}
}
