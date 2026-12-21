package com.pocketwise.notification.service;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.notification.channel.ChannelSender;
import com.pocketwise.notification.dto.NotificationDtos.NotificationPage;
import com.pocketwise.notification.dto.NotificationDtos.NotificationResponse;
import com.pocketwise.notification.model.NotificationChannel;
import com.pocketwise.notification.model.NotificationType;
import com.pocketwise.notification.service.NotificationPreferenceService.Settings;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates notifications idempotently (one per user and key) and queues a delivery per enabled external
 * channel the user can receive on. External deliveries wait for the end of the user's quiet hours.
 */
@Service
public class NotificationService {

    private final JdbcTemplate jdbc;
    private final NotificationPreferenceService preferences;
    private final List<ChannelSender> senders;
    private final UserRepository users;
    private final Clock clock;

    public NotificationService(JdbcTemplate jdbc, NotificationPreferenceService preferences,
            List<ChannelSender> senders, UserRepository users, Clock clock) {
        this.jdbc = jdbc;
        this.preferences = preferences;
        this.senders = senders;
        this.users = users;
        this.clock = clock;
    }

    /** A notification to create. {@code key} makes it idempotent per user, e.g. "bill-due:&lt;occurrence id&gt;". */
    public record Draft(NotificationType type, String key, String title, String body, String link) {}

    /** True if it was new. Repeating the same key never notifies twice. */
    @Transactional
    public boolean notify(UUID userId, Draft d) {
        Set<NotificationChannel> on = preferences.enabled(userId).get(d.type());
        if (on.isEmpty()) {
            return false;
        }
        Instant now = clock.instant();
        UUID id = UUID.randomUUID();
        int inserted = jdbc.update("""
                INSERT INTO notifications (id, user_id, type, idempotency_key, title, body, link, in_app, created_at, read_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (user_id, idempotency_key) DO NOTHING
                """, id, userId, d.type().name(), truncate(d.key(), 160), truncate(d.title(), 160),
                truncate(d.body(), 500), d.link(), on.contains(NotificationChannel.IN_APP), Timestamp.from(now),
                on.contains(NotificationChannel.IN_APP) ? null : Timestamp.from(now));
        if (inserted == 0) {
            return false;
        }
        User user = users.findById(userId).orElse(null);
        if (user == null) {
            return true;
        }
        Settings s = preferences.settings(userId);
        Instant at = QuietHours.deliverAt(now, ZoneId.of(user.getTimezone()), s.quietStart(), s.quietEnd());
        for (ChannelSender sender : senders) {
            if (on.contains(sender.channel()) && sender.configured() && sender.hasTarget(userId)) {
                jdbc.update("""
                        INSERT INTO notification_deliveries (id, notification_id, user_id, channel, status, next_attempt_at)
                        VALUES (?, ?, ?, ?, 'PENDING', ?) ON CONFLICT (notification_id, channel) DO NOTHING
                        """, UUID.randomUUID(), id, userId, sender.channel().name(), Timestamp.from(at));
            }
        }
        return true;
    }

    @Transactional(readOnly = true)
    public NotificationPage list(UUID userId, boolean unreadOnly, int page, int size) {
        int safeSize = Math.clamp(size, 1, 50);
        int safePage = Math.max(0, page);
        String filter = unreadOnly ? " AND read_at IS NULL" : "";
        long total = jdbc.queryForObject("SELECT count(*) FROM notifications WHERE user_id = ? AND in_app" + filter,
                Long.class, userId);
        List<NotificationResponse> items = jdbc.query("""
                SELECT id, type, title, body, link, created_at, read_at FROM notifications
                WHERE user_id = ? AND in_app""" + filter + " ORDER BY created_at DESC, id LIMIT ? OFFSET ?",
                (rs, i) -> new NotificationResponse(rs.getObject(1, UUID.class),
                        NotificationType.valueOf(rs.getString(2)), rs.getString(3), rs.getString(4), rs.getString(5),
                        rs.getTimestamp(6).toInstant(), rs.getTimestamp(7) != null),
                userId, safeSize, (long) safePage * safeSize);
        return new NotificationPage(items, safePage, safeSize, total, (int) ((total + safeSize - 1) / safeSize),
                unreadCount(userId));
    }

    @Transactional(readOnly = true)
    public long unreadCount(UUID userId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM notifications WHERE user_id = ? AND in_app AND read_at IS NULL", Long.class, userId);
    }

    @Transactional
    public void markRead(UUID userId, UUID notificationId) {
        int n = jdbc.update("UPDATE notifications SET read_at = COALESCE(read_at, ?) WHERE id = ? AND user_id = ?",
                Timestamp.from(clock.instant()), notificationId, userId);
        if (n == 0) {
            throw ApiException.notFound();
        }
    }

    @Transactional
    public void markAllRead(UUID userId) {
        jdbc.update("UPDATE notifications SET read_at = ? WHERE user_id = ? AND read_at IS NULL",
                Timestamp.from(clock.instant()), userId);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "…";
    }
}
