package com.pocketwise.transaction.entity;

/** Manual entries default to POSTED; PENDING matters once bank imports arrive. */
public enum TransactionStatus {
    PENDING, POSTED
}
