package com.pocketwise.transaction.dto;

import com.pocketwise.transaction.entity.TransactionDirection;
import java.time.LocalDate;
import java.util.UUID;

/** Query parameters for listing; all optional. {@code accountId} matches either side of a transfer. */
public record TransactionFilter(LocalDate from, LocalDate to, UUID accountId, UUID categoryId,
        TransactionDirection direction, String q, Boolean uncategorized) {}
