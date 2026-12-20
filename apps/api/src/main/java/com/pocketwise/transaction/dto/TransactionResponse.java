package com.pocketwise.transaction.dto;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.transaction.entity.PaymentMethod;
import com.pocketwise.transaction.entity.Transaction;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.entity.TransactionSource;
import com.pocketwise.transaction.entity.TransactionStatus;
import com.pocketwise.transaction.service.TransactionLink;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record TransactionResponse(UUID id, String description, String amount, String currency,
        TransactionDirection direction, LocalDate transactionDate, UUID accountId, UUID transferAccountId,
        UUID categoryId, PaymentMethod paymentMethod, TransactionStatus status, TransactionSource source, String notes,
        TransactionLink link, Instant createdAt) {

    public static TransactionResponse from(Transaction t, TransactionLink link) {
        return new TransactionResponse(t.getId(), t.getDescription(), MoneyMath.format(t.getAmount()), t.getCurrency(),
                t.getDirection(), t.getTransactionDate(), t.getAccountId(), t.getTransferAccountId(), t.getCategoryId(),
                t.getPaymentMethod(), t.getStatus(), t.getSource(), t.getNotes(), link, t.getCreatedAt());
    }
}
