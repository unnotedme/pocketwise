package com.pocketwise.bill.dto;

import com.pocketwise.common.money.MoneyAmount;
import jakarta.validation.constraints.NotNull;

/** Adjusts one occurrence's amount (variable bills such as hydro). */
public record UpdateOccurrenceRequest(@NotNull @MoneyAmount String amount) {}
