package com.pocketwise.income.entity;

/** EXPECTED money is never treated as received; only RECEIVED counts. */
public enum IncomeOccurrenceStatus {
    EXPECTED,
    RECEIVED,
    MISSED
}
