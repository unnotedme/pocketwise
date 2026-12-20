package com.pocketwise.bill.entity;

/** Stored state. The API reports a richer {@code EffectiveBillStatus} derived from the due date. */
public enum BillOccurrenceStatus {
    UPCOMING,
    PAID,
    SKIPPED
}
