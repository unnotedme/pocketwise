package com.pocketwise.transaction.dto;

import com.pocketwise.common.money.MoneyAmount;
import com.pocketwise.common.ownership.Ownership;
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
 * {@code ownership}: null keeps the current sharing (PRIVATE for new records); SHARED needs a household.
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
        @Size(max = 1000) String notes,
        Ownership ownership) {

    /** Phase 2 shape (no ownership): keeps an existing record's sharing as it is. */
    public TransactionRequest(String description, String amount, TransactionDirection direction,
            LocalDate transactionDate, UUID accountId, UUID transferAccountId, UUID categoryId, String currency,
            PaymentMethod paymentMethod, TransactionStatus status, String notes) {
        this(description, amount, direction, transactionDate, accountId, transferAccountId, categoryId, currency,
                paymentMethod, status, notes, null);
    }
}
