package com.pocketwise.account.dto;

import com.pocketwise.common.money.MoneyAmount;
import jakarta.validation.constraints.NotNull;

/** "My balance is X right now." Transactions entered afterwards adjust from this point. */
public record SetBalanceRequest(@NotNull @MoneyAmount(positive = false) String currentBalance) {}
