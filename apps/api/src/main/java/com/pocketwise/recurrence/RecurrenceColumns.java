package com.pocketwise.recurrence;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.LocalDate;

/** JPA mapping of a {@link RecurrenceRule} into recurrence_* columns of the owning table. */
@Embeddable
public class RecurrenceColumns {

    @Enumerated(EnumType.STRING)
    @Column(name = "recurrence_frequency", nullable = false, length = 15)
    private Frequency frequency;

    @Column(name = "recurrence_interval", nullable = false)
    private short interval;

    @Column(name = "recurrence_anchor_date", nullable = false)
    private LocalDate anchorDate;

    @Column(name = "recurrence_day_of_month")
    private Short dayOfMonth;

    @Column(name = "recurrence_second_day")
    private Short secondDayOfMonth;

    @Column(name = "recurrence_end_date")
    private LocalDate endDate;

    protected RecurrenceColumns() {}

    public static RecurrenceColumns from(RecurrenceRule rule) {
        RecurrenceColumns c = new RecurrenceColumns();
        c.frequency = rule.frequency();
        c.interval = (short) rule.interval();
        c.anchorDate = rule.anchorDate();
        c.dayOfMonth = rule.dayOfMonth() == null ? null : rule.dayOfMonth().shortValue();
        c.secondDayOfMonth = rule.secondDayOfMonth() == null ? null : rule.secondDayOfMonth().shortValue();
        c.endDate = rule.endDate();
        return c;
    }

    public RecurrenceRule toRule() {
        return new RecurrenceRule(frequency, interval, anchorDate,
                dayOfMonth == null ? null : dayOfMonth.intValue(),
                secondDayOfMonth == null ? null : secondDayOfMonth.intValue(), endDate);
    }
}
