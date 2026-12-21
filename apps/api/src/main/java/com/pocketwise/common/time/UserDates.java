package com.pocketwise.common.time;

import com.pocketwise.common.error.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Component;

/** Calendar dates as the user sees them. "Today" depends on the user's timezone, not the server's. */
@Component
public class UserDates {

    /** Upper bound for date-range queries (calendar, occurrences), protecting the generator and DB. */
    public static final int MAX_RANGE_DAYS = 400;

    private final Clock clock;

    public UserDates(Clock clock) {
        this.clock = clock;
    }

    public LocalDate today(String timezone) {
        return LocalDate.now(clock.withZone(ZoneId.of(timezone)));
    }

    public static void requireRange(LocalDate from, LocalDate to, int maxDays) {
        if (from == null || to == null) {
            throw ApiException.validation("from and to are required");
        }
        if (to.isBefore(from)) {
            throw ApiException.validation("to must be on or after from");
        }
        if (ChronoUnit.DAYS.between(from, to) > maxDays) {
            throw ApiException.validation("date range can be at most " + maxDays + " days");
        }
    }
}
