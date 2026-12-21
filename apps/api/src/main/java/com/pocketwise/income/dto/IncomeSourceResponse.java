package com.pocketwise.income.dto;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.Ownership;
import com.pocketwise.income.entity.AmountBasis;
import com.pocketwise.income.entity.IncomeSource;
import com.pocketwise.income.entity.IncomeType;
import com.pocketwise.recurrence.RecurrenceDto;
import java.time.LocalDate;
import java.util.UUID;

/** {@code nextExpectedDate} is the next payday not yet received or marked missed (null if none). */
public record IncomeSourceResponse(UUID id, String name, IncomeType type, String amount, String currency,
        AmountBasis amountBasis, UUID accountId, UUID categoryId, RecurrenceDto schedule, boolean active, String notes,
        LocalDate nextExpectedDate, Ownership ownership) {

    public static IncomeSourceResponse from(IncomeSource s, LocalDate next) {
        return new IncomeSourceResponse(s.getId(), s.getName(), s.getType(), MoneyMath.format(s.getAmount()),
                s.getCurrency(), s.getAmountBasis(), s.getAccountId(), s.getCategoryId(), RecurrenceDto.from(s.rule()),
                s.isActive(), s.getNotes(), next, s.getOwnership());
    }
}
