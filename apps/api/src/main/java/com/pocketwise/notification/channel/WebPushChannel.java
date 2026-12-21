package com.pocketwise.notification.channel;

import com.pocketwise.notification.config.NotificationProperties;
import com.pocketwise.notification.model.NotificationChannel;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.ObjectMapper;

/** Browser notifications through the browsers' push services (VAPID + aes128gcm). Off without VAPID keys. */
@Component
public class WebPushChannel implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(WebPushChannel.class);

    private final NotificationProperties.WebPush config;
    private final WebPushCrypto crypto;
    private final JdbcTemplate jdbc;
    private final RestClient http;
    private final ObjectMapper json;
    private final Clock clock;

    @org.springframework.beans.factory.annotation.Autowired
    public WebPushChannel(NotificationProperties props, JdbcTemplate jdbc, ObjectMapper json, Clock clock,
            org.springframework.beans.factory.ObjectProvider<RestClient.Builder> builder) {
        this.config = props.webPush();
        this.crypto = config.configured() ? new WebPushCrypto(config.publicKey(), config.privateKey()) : null;
        this.jdbc = jdbc;
        this.http = builder.getIfAvailable(RestClient::builder).build();
        this.json = json;
        this.clock = clock;
    }

    /** For tests: a client bound to a mock server. */
    WebPushChannel(NotificationProperties props, JdbcTemplate jdbc, ObjectMapper json, Clock clock, RestClient http) {
        this.config = props.webPush();
        this.crypto = config.configured() ? new WebPushCrypto(config.publicKey(), config.privateKey()) : null;
        this.jdbc = jdbc;
        this.http = http;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.WEB_PUSH;
    }

    @Override
    public boolean configured() {
        return crypto != null;
    }

    public String publicKey() {
        return crypto == null ? null : crypto.publicKey();
    }

    @Override
    public boolean hasTarget(UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM push_subscriptions WHERE user_id = ? AND kind = 'WEB_PUSH'",
                Integer.class, userId) > 0;
    }

    @Override
    public Outcome send(Delivery d) {
        record Sub(UUID id, String endpoint, String p256dh, String auth) {}
        List<Sub> subs = jdbc.query("""
                SELECT id, token, p256dh, auth_secret FROM push_subscriptions WHERE user_id = ? AND kind = 'WEB_PUSH'
                """, (rs, i) -> new Sub(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4)), d.userId());
        if (subs.isEmpty()) {
            return Outcome.skipped("NO_BROWSER");
        }
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("title", d.title());
        message.put("body", d.body());
        message.put("link", d.link() == null ? "/dashboard" : d.link());
        message.put("tag", d.notificationId().toString());
        byte[] payload = json.writeValueAsString(message).getBytes(StandardCharsets.UTF_8);
        int sent = 0;
        String retry = null;
        for (Sub s : subs) {
            if (!PushEndpoints.allowed(s.endpoint())) {
                remove(s.id());
                continue;
            }
            try {
                http.post().uri(s.endpoint())
                        .header("TTL", "86400")
                        .header("Urgency", "normal")
                        .header("Content-Encoding", "aes128gcm")
                        .header("Authorization", crypto.vapidHeader(s.endpoint(), subject(), clock.instant()))
                        .contentType(MediaType.APPLICATION_OCTET_STREAM)
                        .body(WebPushCrypto.encrypt(payload, s.p256dh(), s.auth()))
                        .retrieve().toBodilessEntity();
                jdbc.update("UPDATE push_subscriptions SET last_used_at = now() WHERE id = ?", s.id());
                sent++;
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                if (status == 404 || status == 410) {
                    remove(s.id()); // the browser unsubscribed
                } else if (status == 429 || status >= 500) {
                    retry = "HTTP_" + status;
                } else {
                    log.warn("Web push rejected with HTTP {} for delivery {}", status, d.id());
                }
            } catch (ResourceAccessException e) {
                retry = "UNREACHABLE";
            }
        }
        if (sent > 0) return Outcome.sent();
        return retry != null ? Outcome.retry(retry) : Outcome.skipped("NO_BROWSER");
    }

    private String subject() {
        return config.subject() == null || config.subject().isBlank() ? "mailto:support@pocketwise.local" : config.subject();
    }

    private void remove(UUID subscriptionId) {
        jdbc.update("DELETE FROM push_subscriptions WHERE id = ?", subscriptionId);
    }
}
