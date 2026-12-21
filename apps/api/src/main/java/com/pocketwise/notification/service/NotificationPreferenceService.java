package com.pocketwise.notification.service;

import com.pocketwise.notification.model.NotificationChannel;
import com.pocketwise.notification.model.NotificationType;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Per-type channel switches (defaults plus the user's overrides) and reminder settings. */
@Service
public class NotificationPreferenceService {

    public static final int DEFAULT_LEAD_DAYS = 3;
    public static final LocalTime DEFAULT_QUIET_START = LocalTime.of(22, 0);
    public static final LocalTime DEFAULT_QUIET_END = LocalTime.of(7, 0);

    /** {@code quietStart}/{@code quietEnd} null: no quiet hours. */
    public record Settings(int billLeadDays, LocalTime quietStart, LocalTime quietEnd) {
        public static Settings defaults() {
            return new Settings(DEFAULT_LEAD_DAYS, DEFAULT_QUIET_START, DEFAULT_QUIET_END);
        }
    }

    private final JdbcTemplate jdbc;

    public NotificationPreferenceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Map<NotificationType, Set<NotificationChannel>> enabled(UUID userId) {
        Map<NotificationType, Set<NotificationChannel>> out = new EnumMap<>(NotificationType.class);
        for (NotificationType t : NotificationType.values()) {
            EnumSet<NotificationChannel> on = EnumSet.noneOf(NotificationChannel.class);
            for (NotificationChannel c : NotificationChannel.values()) {
                if (t.onByDefault(c)) on.add(c);
            }
            out.put(t, on);
        }
        jdbc.query("SELECT type, channel, enabled FROM notification_preferences WHERE user_id = ?", rs -> {
            NotificationType t = NotificationType.valueOf(rs.getString(1));
            NotificationChannel c = NotificationChannel.valueOf(rs.getString(2));
            if (rs.getBoolean(3)) out.get(t).add(c);
            else out.get(t).remove(c);
        }, userId);
        return out;
    }

    @Transactional(readOnly = true)
    public Settings settings(UUID userId) {
        return jdbc.query("""
                SELECT bill_lead_days, quiet_start, quiet_end FROM notification_settings WHERE user_id = ?
                """, rs -> rs.next()
                ? new Settings(rs.getInt(1), toLocal(rs.getTime(2)), toLocal(rs.getTime(3)))
                : Settings.defaults(), userId);
    }

    @Transactional
    public void save(UUID userId, Settings settings, Map<NotificationType, Set<NotificationChannel>> enabled) {
        jdbc.update("""
                INSERT INTO notification_settings (user_id, bill_lead_days, quiet_start, quiet_end, updated_at)
                VALUES (?, ?, ?, ?, now())
                ON CONFLICT (user_id) DO UPDATE SET bill_lead_days = EXCLUDED.bill_lead_days,
                    quiet_start = EXCLUDED.quiet_start, quiet_end = EXCLUDED.quiet_end, updated_at = now()
                """, userId, settings.billLeadDays(), toSql(settings.quietStart()), toSql(settings.quietEnd()));
        jdbc.update("DELETE FROM notification_preferences WHERE user_id = ?", userId);
        for (var e : enabled.entrySet()) {
            for (NotificationChannel c : NotificationChannel.values()) {
                boolean on = e.getValue().contains(c);
                if (on != e.getKey().onByDefault(c)) {
                    jdbc.update("""
                            INSERT INTO notification_preferences (user_id, type, channel, enabled) VALUES (?, ?, ?, ?)
                            """, userId, e.getKey().name(), c.name(), on);
                }
            }
        }
    }

    private static LocalTime toLocal(java.sql.Time t) {
        return t == null ? null : t.toLocalTime();
    }

    private static java.sql.Time toSql(LocalTime t) {
        return t == null ? null : java.sql.Time.valueOf(t);
    }
}
