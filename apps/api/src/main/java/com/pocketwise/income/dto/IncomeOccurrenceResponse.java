package com.pocketwise.income.dto;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.income.entity.IncomeOccurrence;
import com.pocketwise.income.entity.IncomeOccurrenceStatus;
import com.pocketwise.income.entity.IncomeSource;
import java.time.LocalDate;
import java.util.UUID;

/** {@code late} = still EXPECTED after its date. Expected money is never reported as received. */
public record IncomeOccurrenceResponse(UUID id, UUID sourceId, String sourceName, LocalDate expectedDate,
        String expectedAmount, String currency, IncomeOccurrenceStatus status, boolean late, String receivedAmount,
        LocalDate receivedOn, UUID transactionId, UUID accountId) {

    public static IncomeOccurrenceResponse from(IncomeOccurrence o, IncomeSource source, LocalDate today) {
        return new IncomeOccurrenceResponse(o.getId(), o.getIncomeSourceId(), source == null ? "Income" : source.getName(),
                o.getExpectedDate(), MoneyMath.format(o.getExpectedAmount()), o.getCurrency(), o.getStatus(),
                o.getStatus() == IncomeOccurrenceStatus.EXPECTED && o.getExpectedDate().isBefore(today),
                MoneyMath.format(o.getReceivedAmount()), o.getReceivedOn(), o.getTransactionId(),
                source == null ? null : source.getAccountId());
    }
}
