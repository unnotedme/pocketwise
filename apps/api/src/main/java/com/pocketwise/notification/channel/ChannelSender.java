package com.pocketwise.notification.channel;

import com.pocketwise.notification.model.NotificationChannel;
import java.util.UUID;

/** One external channel. Implementations never log message bodies, tokens or full addresses. */
public interface ChannelSender {

    NotificationChannel channel();

    /** Credentials present: without them the channel is offered to no one. */
    boolean configured();

    /** Whether this user can receive on this channel right now (a verified email, a registered device…). */
    boolean hasTarget(UUID userId);

    Outcome send(Delivery delivery);

    /** What the worker needs to send one notification on one channel. */
    record Delivery(UUID id, UUID notificationId, UUID userId, String type, String title, String body, String link,
            String email, String displayName, boolean emailVerified) {}

    enum Status { SENT, SKIPPED, RETRY, FAILED }

    /** {@code code}: short, non-sensitive reason (e.g. "HTTP_503", "NO_DEVICE") kept on the delivery row. */
    record Outcome(Status status, String code) {
        public static Outcome sent() { return new Outcome(Status.SENT, null); }
        public static Outcome skipped(String code) { return new Outcome(Status.SKIPPED, code); }
        public static Outcome retry(String code) { return new Outcome(Status.RETRY, code); }
        public static Outcome failed(String code) { return new Outcome(Status.FAILED, code); }
    }
}
