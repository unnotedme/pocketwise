package com.pocketwise.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.pocketwise.notification.service.QuietHours;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class QuietHoursTest {

    static final ZoneId HALIFAX = ZoneId.of("America/Halifax");
    static final LocalTime TEN_PM = LocalTime.of(22, 0);
    static final LocalTime SEVEN_AM = LocalTime.of(7, 0);

    @Test
    void overnightWindow() {
        assertThat(QuietHours.contains(TEN_PM, SEVEN_AM, LocalTime.of(23, 30))).isTrue();
        assertThat(QuietHours.contains(TEN_PM, SEVEN_AM, LocalTime.of(3, 0))).isTrue();
        assertThat(QuietHours.contains(TEN_PM, SEVEN_AM, LocalTime.of(7, 0))).isFalse();
        assertThat(QuietHours.contains(TEN_PM, SEVEN_AM, LocalTime.of(12, 0))).isFalse();
        assertThat(QuietHours.contains(null, null, LocalTime.of(3, 0))).isFalse();
    }

    @Test
    void sameDayWindow() {
        assertThat(QuietHours.contains(LocalTime.of(9, 0), LocalTime.of(17, 0), LocalTime.of(12, 0))).isTrue();
        assertThat(QuietHours.contains(LocalTime.of(9, 0), LocalTime.of(17, 0), LocalTime.of(18, 0))).isFalse();
    }

    @Test
    void deliveryWaitsUntilQuietHoursEndInTheUsersTimezone() {
        // 23:30 Halifax (AST, UTC-4) on Dec 20 = 03:30Z Dec 21 → 07:00 Halifax Dec 21 = 11:00Z.
        Instant late = Instant.parse("2026-12-21T03:30:00Z");
        assertThat(QuietHours.deliverAt(late, HALIFAX, TEN_PM, SEVEN_AM)).isEqualTo(Instant.parse("2026-12-21T11:00:00Z"));
        // 03:00 Halifax → 07:00 the same morning.
        Instant early = Instant.parse("2026-12-21T07:00:00Z");
        assertThat(QuietHours.deliverAt(early, HALIFAX, TEN_PM, SEVEN_AM)).isEqualTo(Instant.parse("2026-12-21T11:00:00Z"));
        Instant noon = Instant.parse("2026-12-21T16:00:00Z");
        assertThat(QuietHours.deliverAt(noon, HALIFAX, TEN_PM, SEVEN_AM)).isEqualTo(noon);
    }
}
