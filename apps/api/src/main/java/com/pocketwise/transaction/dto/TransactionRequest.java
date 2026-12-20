package com.pocketwise.transaction.dto;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.transaction.entity.PaymentMethod;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.entity.TransactionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Create (POST) and full replace (PUT). Only amount and description are required: everything else
 * has a sensible default (direction DEBIT, today, the account's currency or the user's default).
 */
public record TransactionRequest(
        @NotBlank @Size(max = 200) String description,
        @NotNull @MoneyAmount String amount,
        TransactionDirection direction,
        LocalDate transactionDate,
        UUID accountId,
        UUID transferAccountId,
        UUID categoryId,
        @Pattern(regexp = "^[A-Z]{3}$") String currency,
        PaymentMethod paymentMethod,
        TransactionStatus status,
        @Size(max = 1000) String notes) {}
