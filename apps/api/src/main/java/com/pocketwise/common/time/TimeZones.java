package com.pocketwise.common.time;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

public final class TimeZones {

    public static final String DEFAULT = "America/Halifax";

    /** Canadian zones listed first in pickers, west → east order reversed for the initial market. */
    public static final List<String> CANADIAN = List.of(
            "America/St_Johns", "America/Halifax", "America/Moncton", "America/Toronto", "America/Winnipeg",
            "America/Regina", "America/Edmonton", "America/Vancouver", "America/Whitehorse");

    private static final List<String> ALL = buildAll();

    private TimeZones() {}

    public static boolean isValid(String zone) {
        if (zone == null || zone.isBlank() || !zone.contains("/")) {
            return false;
        }
        try {
            ZoneId.of(zone);
            return ZoneId.getAvailableZoneIds().contains(zone);
        } catch (DateTimeException e) {
            return false;
        }
    }

    public static List<String> all() {
        return ALL;
    }

    private static List<String> buildAll() {
        Set<String> canadian = Set.copyOf(CANADIAN);
        List<String> rest = ZoneId.getAvailableZoneIds().stream()
                .filter(z -> z.matches("^(Africa|America|Antarctica|Asia|Atlantic|Australia|Europe|Indian|Pacific)/.+"))
                .filter(z -> !canadian.contains(z))
                .sorted()
                .toList();
        return Stream.concat(CANADIAN.stream(), rest.stream()).collect(ArrayList::new, ArrayList::add, ArrayList::addAll);
    }
}
