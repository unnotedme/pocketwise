package com.pocketwise.recurrence;

/** How often a bill or income source repeats. */
public enum Frequency {
    /** A single date; no repetition. */
    ONCE,
    WEEKLY,
    BIWEEKLY,
    /** Two fixed days each month (default 15th and last day, see PRD A6). */
    TWICE_MONTHLY,
    MONTHLY,
    QUARTERLY,
    ANNUALLY,
    /** No predictable schedule: occurrences are never generated automatically. */
    IRREGULAR
}
