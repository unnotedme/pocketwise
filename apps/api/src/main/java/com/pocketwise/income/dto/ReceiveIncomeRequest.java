package com.pocketwise.income.dto;

import com.pocketwise.common.money.MoneyAmount;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Confirms a payday arrived. Defaults: the expected amount, today, the source's deposit account, and
 * recording a matching income transaction (set {@code recordTransaction=false} if you already
 * entered it by hand).
 */
public record ReceiveIncomeRequest(@MoneyAmount String amount, LocalDate receivedOn, UUID accountId,
        Boolean recordTransaction) {}
