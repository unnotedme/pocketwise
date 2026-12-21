package com.pocketwise.transaction.dto;

import com.pocketwise.common.money.MoneyMath;
import com.pocketwise.common.ownership.Ownership;
import com.pocketwise.transaction.entity.PaymentMethod;
import com.pocketwise.transaction.entity.Transaction;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.entity.TransactionSource;
import com.pocketwise.transaction.entity.TransactionStatus;
import com.pocketwise.transaction.service.TransactionLink;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * {@code editable} is false for another member's shared transaction: it is shown read-only and its
 * account, payment method and bill/income link (which point at the owner's private records) are left out.
 * {@code categoryName} lets other members label a category that is custom to the owner. {@code fromBank}: came
 * from (or was matched with) a bank connection, so amount, date and account follow the bank; {@code bankMatched}:
 * the user entered it and the bank later confirmed it.
 */
public record TransactionResponse(UUID id, String description, String amount, String currency,
        TransactionDirection direction, LocalDate transactionDate, UUID accountId, UUID transferAccountId,
        UUID categoryId, PaymentMethod paymentMethod, TransactionStatus status, TransactionSource source, String notes,
        TransactionLink link, Instant createdAt, Ownership ownership, UUID ownerUserId, String ownerName,
        String categoryName, boolean editable, boolean fromBank, boolean bankMatched) {

    public static TransactionResponse from(Transaction t, TransactionLink link) {
        return of(t, link, true, null, null);
    }

    public static TransactionResponse of(Transaction t, TransactionLink link, boolean mine, String ownerName,
            String categoryName) {
        return new TransactionResponse(t.getId(), t.getDescription(), MoneyMath.format(t.getAmount()), t.getCurrency(),
                t.getDirection(), t.getTransactionDate(), mine ? t.getAccountId() : null,
                mine ? t.getTransferAccountId() : null, t.getCategoryId(), mine ? t.getPaymentMethod() : null,
                t.getStatus(), t.getSource(), t.getNotes(), mine ? link : null, t.getCreatedAt(), t.getOwnership(),
                t.getOwnerUserId(), ownerName, categoryName, mine, t.isFromBank(), t.getBankMatchedAt() != null);
    }
}
