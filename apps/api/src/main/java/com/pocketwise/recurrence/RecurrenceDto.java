package com.pocketwise.recurrence;

import com.pocketwise.common.error.ApiException;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;

/**
 * Wire form of a schedule. {@code startDate} is the first occurrence (e.g. the next payday or the
 * next due date).
 */
public record RecurrenceDto(
        @NotNull Frequency frequency,
        @Min(1) @Max(RecurrenceRule.MAX_INTERVAL) Integer interval,
        @NotNull LocalDate startDate,
        @Min(1) @Max(31) Integer dayOfMonth,
        @Min(1) @Max(31) Integer secondDayOfMonth,
        LocalDate endDate) {

    public RecurrenceRule toRule() {
        int i = interval == null ? 1 : interval;
        List<String> problems = RecurrenceRule.problems(frequency, i, startDate, dayOfMonth, secondDayOfMonth, endDate);
        if (!problems.isEmpty()) {
            throw ApiException.validation("Schedule: " + String.join("; ", problems));
        }
        return new RecurrenceRule(frequency, i, startDate, dayOfMonth, secondDayOfMonth, endDate);
    }

    public static RecurrenceDto from(RecurrenceRule rule) {
        return new RecurrenceDto(rule.frequency(), rule.interval(), rule.anchorDate(), rule.dayOfMonth(),
                rule.secondDayOfMonth(), rule.endDate());
    }
}
