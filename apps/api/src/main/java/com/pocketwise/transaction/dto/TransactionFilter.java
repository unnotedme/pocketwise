package com.pocketwise.transaction.dto;

import com.pocketwise.transaction.entity.TransactionDirection;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Query parameters for listing; all optional. {@code accountId} matches either side of a transfer.
 * {@code scope}: MINE (default) is everything you entered; HOUSEHOLD is every member's shared transactions.
 */
public record TransactionFilter(LocalDate from, LocalDate to, UUID accountId, UUID categoryId,
        TransactionDirection direction, String q, Boolean uncategorized, Scope scope) {

    public enum Scope {
        MINE,
        HOUSEHOLD
    }

    public TransactionFilter(LocalDate from, LocalDate to, UUID accountId, UUID categoryId,
            TransactionDirection direction, String q, Boolean uncategorized) {
        this(from, to, accountId, categoryId, direction, q, uncategorized, Scope.MINE);
    }
}
