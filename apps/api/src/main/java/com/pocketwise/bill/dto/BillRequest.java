package com.pocketwise.bill.dto;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.common.ownership.Ownership;
import com.pocketwise.recurrence.RecurrenceDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Create (POST) and full replace (PUT). {@code schedule.startDate} is the next due date.
 * {@code ownership}: null keeps the current sharing. {@code responsibleUserId} (shared bills only): the
 * household member expected to pay; null means you.
 */
public record BillRequest(
        @NotBlank @Size(max = 80) String name,
        @NotNull @MoneyAmount String amount,
        @Pattern(regexp = "^[A-Z]{3}$") String currency,
        UUID categoryId,
        UUID accountId,
        @NotNull @Valid RecurrenceDto schedule,
        Boolean autopay,
        @Min(0) @Max(30) Integer reminderDaysBefore,
        @Size(max = 1000) String notes,
        Ownership ownership,
        UUID responsibleUserId) {

    public BillRequest(String name, String amount, String currency, UUID categoryId, UUID accountId,
            RecurrenceDto schedule, Boolean autopay, Integer reminderDaysBefore, String notes) {
        this(name, amount, currency, categoryId, accountId, schedule, autopay, reminderDaysBefore, notes, null, null);
    }
}
