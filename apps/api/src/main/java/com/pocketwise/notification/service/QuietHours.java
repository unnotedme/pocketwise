package com.pocketwise.notification.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

/** When an external notification may go out, given the user's quiet hours in their own timezone. */
public final class QuietHours {

    private QuietHours() {}

    public static boolean contains(LocalTime start, LocalTime end, LocalTime t) {
        if (start == null || end == null || start.equals(end)) return false;
        return start.isBefore(end) ? !t.isBefore(start) && t.isBefore(end) : !t.isBefore(start) || t.isBefore(end);
    }

    /** {@code now} if outside quiet hours, otherwise the moment they end (today or tomorrow, local time). */
    public static Instant deliverAt(Instant now, ZoneId zone, LocalTime start, LocalTime end) {
        LocalDateTime local = LocalDateTime.ofInstant(now, zone);
        if (!contains(start, end, local.toLocalTime())) return now;
        LocalDateTime release = local.toLocalDate().atTime(end);
        if (!release.isAfter(local)) release = release.plusDays(1);
        return release.atZone(zone).toInstant();
    }
}
