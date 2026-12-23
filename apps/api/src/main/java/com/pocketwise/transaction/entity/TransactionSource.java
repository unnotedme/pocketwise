package com.pocketwise.transaction.entity;

/** RECURRING = recorded from a bill payment or a received income occurrence. FILE_IMPORT = from a statement file. */
public enum TransactionSource {
    MANUAL, BANK_IMPORT, RECURRING, ADJUSTMENT, FILE_IMPORT
}
