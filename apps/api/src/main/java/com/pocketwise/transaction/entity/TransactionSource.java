package com.pocketwise.transaction.entity;

/** RECURRING = recorded from a bill payment or a received income occurrence. */
public enum TransactionSource {
    MANUAL, BANK_IMPORT, RECURRING, ADJUSTMENT
}
