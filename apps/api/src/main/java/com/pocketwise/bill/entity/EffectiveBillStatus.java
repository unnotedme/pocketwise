package com.pocketwise.bill.entity;

import java.time.LocalDate;

/** What the user sees. DUE/OVERDUE are computed from "today" in the user's timezone, never stored. */
public enum EffectiveBillStatus {
    UPCOMING,
    DUE,
    OVERDUE,
    PAID,
    SKIPPED;

    public static EffectiveBillStatus of(BillOccurrenceStatus stored, LocalDate dueDate, LocalDate today) {
        return switch (stored) {
            case PAID -> PAID;
            case SKIPPED -> SKIPPED;
            case UPCOMING -> dueDate.isBefore(today) ? OVERDUE : dueDate.isEqual(today) ? DUE : UPCOMING;
        };
    }
}
