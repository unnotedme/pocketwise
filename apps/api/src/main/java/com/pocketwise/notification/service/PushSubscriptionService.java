package com.pocketwise.notification.service;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.notification.channel.PushEndpoints;
import com.pocketwise.notification.dto.NotificationDtos.PushSubscriptionRequest;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Devices and browsers that receive push. Registering an existing token moves it to the current user. */
@Service
public class PushSubscriptionService {

    private final JdbcTemplate jdbc;
    private final Clock clock;

    public PushSubscriptionService(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional
    public void register(UUID userId, PushSubscriptionRequest r) {
        boolean web = "WEB_PUSH".equals(r.kind());
        if (web && (blank(r.p256dh()) || blank(r.auth()) || !PushEndpoints.allowed(r.token()))) {
            throw ApiException.validation("This browser's push service isn't supported");
        }
        if (!web && "WEB".equals(r.platform())) {
            throw ApiException.validation("Device tokens come from the mobile app");
        }
        jdbc.update("""
                INSERT INTO push_subscriptions (id, user_id, kind, token, p256dh, auth_secret, platform, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (kind, token) DO UPDATE SET user_id = EXCLUDED.user_id, p256dh = EXCLUDED.p256dh,
                    auth_secret = EXCLUDED.auth_secret, platform = EXCLUDED.platform, created_at = EXCLUDED.created_at
                """, UUID.randomUUID(), userId, r.kind(), r.token().strip(), web ? r.p256dh().strip() : null,
                web ? r.auth().strip() : null, r.platform(), Timestamp.from(clock.instant()));
    }

    @Transactional
    public void unregister(UUID userId, String kind, String token) {
        jdbc.update("DELETE FROM push_subscriptions WHERE user_id = ? AND kind = ? AND token = ?", userId, kind,
                token.strip());
    }

    /** All of a user's subscriptions of one kind go (e.g. on sign-out everywhere). */
    @Transactional
    public void unregisterAll(UUID userId) {
        jdbc.update("DELETE FROM push_subscriptions WHERE user_id = ?", userId);
    }

    @Transactional(readOnly = true)
    public int count(UUID userId, String kind) {
        return jdbc.queryForObject("SELECT count(*) FROM push_subscriptions WHERE user_id = ? AND kind = ?",
                Integer.class, userId, kind);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
