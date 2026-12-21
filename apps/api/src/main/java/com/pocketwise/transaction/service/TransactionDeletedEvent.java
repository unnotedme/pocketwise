package com.pocketwise.transaction.service;

import java.util.UUID;

/**
 * Published (synchronously, inside the deleting transaction) when a user deletes a transaction, so
 * linked bill payments or income confirmations are undone in the same database transaction.
 */
public record TransactionDeletedEvent(UUID userId, UUID transactionId) {}
