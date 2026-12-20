package com.pocketwise.income.dto;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.income.entity.AmountBasis;
import com.pocketwise.income.entity.IncomeType;
import com.pocketwise.recurrence.RecurrenceDto;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Create (POST) and full replace (PUT). {@code schedule.startDate} is the next expected payday. */
public record IncomeSourceRequest(
        @NotBlank @Size(max = 80) String name,
        @NotNull IncomeType type,
        @NotNull @MoneyAmount String amount,
        @Pattern(regexp = "^[A-Z]{3}$") String currency,
        AmountBasis amountBasis,
        UUID accountId,
        UUID categoryId,
        @NotNull @Valid RecurrenceDto schedule,
        Boolean active,
        @Size(max = 1000) String notes) {}
