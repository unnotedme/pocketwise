package com.pocketwise.notification.service;

import com.pocketwise.notification.channel.ChannelSender;
import com.pocketwise.notification.channel.ChannelSender.Delivery;
import com.pocketwise.notification.channel.ChannelSender.Outcome;
import com.pocketwise.notification.config.NotificationProperties;
import com.pocketwise.notification.model.NotificationChannel;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends queued deliveries. A batch is claimed with {@code FOR UPDATE SKIP LOCKED} and a 5-minute lease, so
 * several instances never send the same delivery and a crashed send is retried. Failures back off (1 min, 5 min,
 * 30 min, 2 h) until {@code maxAttempts}; a channel saying the target is gone marks the delivery skipped.
 */
@Component
public class DeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);
    private static final Duration LEASE = Duration.ofMinutes(5);
    private static final Duration[] BACKOFF = {Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofHours(2)};

    private final JdbcTemplate jdbc;
    private final Map<NotificationChannel, ChannelSender> senders = new EnumMap<>(NotificationChannel.class);
    private final NotificationProperties props;
    private final Clock clock;

    public DeliveryWorker(JdbcTemplate jdbc, List<ChannelSender> senders, NotificationProperties props, Clock clock) {
        this.jdbc = jdbc;
        senders.forEach(s -> this.senders.put(s.channel(), s));
        this.props = props;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "PT30S")
    public void scheduled() {
        if (props.schedulerEnabled()) {
            runOnce();
        }
    }

    /** Sends what's due now; returns how many deliveries it attempted. */
    public int runOnce() {
        Instant now = clock.instant();
        List<Claimed> batch = jdbc.query("""
                UPDATE notification_deliveries d SET next_attempt_at = ?, attempts = d.attempts + 1
                FROM notifications n, users u
                WHERE d.id IN (SELECT id FROM notification_deliveries WHERE status = 'PENDING' AND next_attempt_at <= ?
                               ORDER BY next_attempt_at LIMIT 50 FOR UPDATE SKIP LOCKED)
                  AND n.id = d.notification_id AND u.id = d.user_id
                RETURNING d.id, d.notification_id, d.user_id, d.channel, n.type, n.title, n.body, n.link, u.email,
                          u.display_name, u.email_verified_at IS NOT NULL AND u.deleted_at IS NULL
                """, (rs, i) -> new Claimed(NotificationChannel.valueOf(rs.getString(4)), new Delivery(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                rs.getString(10), rs.getBoolean(11))),
                Timestamp.from(now.plus(LEASE)), Timestamp.from(now));
        for (Claimed claimed : batch) {
            Delivery d = claimed.delivery();
            Outcome outcome;
            ChannelSender sender = senders.get(claimed.channel());
            try {
                outcome = sender == null || !sender.configured() ? Outcome.skipped("NOT_CONFIGURED") : sender.send(d);
            } catch (RuntimeException e) {
                outcome = Outcome.retry(e.getClass().getSimpleName());
            }
            record(d.id(), outcome);
        }
        return batch.size();
    }

    private record Claimed(NotificationChannel channel, Delivery delivery) {}

    private void record(UUID id, Outcome o) {
        Instant now = clock.instant();
        switch (o.status()) {
            case SENT -> jdbc.update("""
                    UPDATE notification_deliveries SET status = 'SENT', sent_at = ?, last_error = NULL WHERE id = ?
                    """, Timestamp.from(now), id);
            case SKIPPED, FAILED -> jdbc.update("UPDATE notification_deliveries SET status = ?, last_error = ? WHERE id = ?",
                    o.status().name(), code(o), id);
            case RETRY -> {
                int attempts = jdbc.queryForObject("SELECT attempts FROM notification_deliveries WHERE id = ?",
                        Integer.class, id);
                if (attempts >= props.maxAttempts()) {
                    jdbc.update("UPDATE notification_deliveries SET status = 'FAILED', last_error = ? WHERE id = ?",
                            code(o), id);
                    log.warn("Delivery {} failed after {} attempts: {}", id, attempts, code(o));
                } else {
                    Duration wait = BACKOFF[Math.min(attempts - 1, BACKOFF.length - 1)];
                    jdbc.update("UPDATE notification_deliveries SET next_attempt_at = ?, last_error = ? WHERE id = ?",
                            Timestamp.from(now.plus(wait)), code(o), id);
                }
            }
        }
    }

    private static String code(Outcome o) {
        String c = o.code() == null ? "UNKNOWN" : o.code();
        return c.length() <= 80 ? c : c.substring(0, 80);
    }
}
