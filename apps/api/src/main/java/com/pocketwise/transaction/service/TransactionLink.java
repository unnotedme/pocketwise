package com.pocketwise.transaction.service;

import java.util.UUID;

/** Shows that a transaction was recorded from a bill payment or a received income occurrence. */
public record TransactionLink(Type type, UUID occurrenceId, String name) {
    public enum Type {
        BILL_PAYMENT,
        INCOME
    }
}
