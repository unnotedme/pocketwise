package com.pocketwise.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.pocketwise.common.time.TimeZones;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class TimeZonesTest {

    @ParameterizedTest
    @ValueSource(strings = {"America/Halifax", "America/St_Johns", "America/Vancouver", "Europe/Paris"})
    void acceptsIanaZones(String zone) {
        assertThat(TimeZones.isValid(zone)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "EST", "UTC+3", "Mars/Olympus", "America/Nowhere", "+02:00"})
    void rejectsAmbiguousOrUnknownZones(String zone) {
        assertThat(TimeZones.isValid(zone)).isFalse();
    }

    @Test
    void canadianZonesComeFirstWithHalifaxDefault() {
        assertThat(TimeZones.all()).startsWith(TimeZones.CANADIAN.toArray(String[]::new));
        assertThat(TimeZones.all()).contains(TimeZones.DEFAULT).doesNotHaveDuplicates();
    }
}
