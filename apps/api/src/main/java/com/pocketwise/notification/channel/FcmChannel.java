package com.pocketwise.notification.channel;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.pocketwise.notification.config.NotificationProperties;
import com.pocketwise.notification.model.NotificationChannel;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Mobile push through Firebase Cloud Messaging (HTTP v1). Authenticates with the service account (OAuth 2 JWT
 * bearer grant, token cached until shortly before it expires). Off unless FCM_SERVICE_ACCOUNT_JSON is set.
 */
@Component
public class FcmChannel implements ChannelSender {

    private static final Logger log = LoggerFactory.getLogger(FcmChannel.class);
    static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";

    private final JdbcTemplate jdbc;
    private final RestClient http;
    private final ObjectMapper json;
    private final Clock clock;
    private final Account account;
    private final String fcmBaseUrl;
    private String accessToken;
    private Instant accessTokenExpires = Instant.EPOCH;

    record Account(String projectId, String clientEmail, PrivateKey key, String tokenUri) {
        @Override
        public String toString() {
            return "Account[projectId=" + projectId + "]";
        }
    }

    @Autowired
    public FcmChannel(NotificationProperties props, JdbcTemplate jdbc, ObjectMapper json, Clock clock,
            ObjectProvider<RestClient.Builder> builder) {
        this(props, jdbc, json, clock, builder.getIfAvailable(RestClient::builder).build(), "https://fcm.googleapis.com");
    }

    FcmChannel(NotificationProperties props, JdbcTemplate jdbc, ObjectMapper json, Clock clock, RestClient http,
            String fcmBaseUrl) {
        this.jdbc = jdbc;
        this.json = json;
        this.clock = clock;
        this.http = http;
        this.fcmBaseUrl = fcmBaseUrl;
        this.account = props.fcm().configured() ? parse(json, props.fcm().serviceAccountJson()) : null;
    }

    static Account parse(ObjectMapper json, String serviceAccountJson) {
        try {
            JsonNode n = json.readTree(serviceAccountJson);
            String pem = n.path("private_key").asString();
            byte[] der = Base64.getMimeDecoder().decode(pem.replace("-----BEGIN PRIVATE KEY-----", "")
                    .replace("-----END PRIVATE KEY-----", "").replaceAll("\\s", ""));
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(der));
            String tokenUri = n.path("token_uri").asString("https://oauth2.googleapis.com/token");
            return new Account(n.path("project_id").asString(), n.path("client_email").asString(), key,
                    tokenUri.isBlank() ? "https://oauth2.googleapis.com/token" : tokenUri);
        } catch (Exception e) {
            throw new IllegalStateException("FCM_SERVICE_ACCOUNT_JSON isn't a valid service account key");
        }
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.PUSH;
    }

    @Override
    public boolean configured() {
        return account != null;
    }

    @Override
    public boolean hasTarget(UUID userId) {
        return jdbc.queryForObject("SELECT count(*) FROM push_subscriptions WHERE user_id = ? AND kind = 'FCM'",
                Integer.class, userId) > 0;
    }

    @Override
    public Outcome send(Delivery d) {
        record Device(UUID id, String token) {}
        List<Device> devices = jdbc.query("SELECT id, token FROM push_subscriptions WHERE user_id = ? AND kind = 'FCM'",
                (rs, i) -> new Device(rs.getObject(1, UUID.class), rs.getString(2)), d.userId());
        if (devices.isEmpty()) {
            return Outcome.skipped("NO_DEVICE");
        }
        String bearer;
        try {
            bearer = accessToken();
        } catch (RestClientResponseException e) {
            return e.getStatusCode().is5xxServerError() ? Outcome.retry("OAUTH_" + e.getStatusCode().value())
                    : Outcome.failed("OAUTH_" + e.getStatusCode().value());
        } catch (ResourceAccessException e) {
            return Outcome.retry("OAUTH_UNREACHABLE");
        }
        int sent = 0;
        String retry = null;
        for (Device device : devices) {
            Map<String, Object> message = Map.of("message", Map.of(
                    "token", device.token(),
                    "notification", Map.of("title", d.title(), "body", d.body()),
                    "data", Map.of("link", d.link() == null ? "/" : d.link(), "type", d.type()),
                    "android", Map.of("priority", "normal"),
                    "apns", Map.of("headers", Map.of("apns-priority", "5"))));
            try {
                http.post().uri(fcmBaseUrl + "/v1/projects/" + account.projectId() + "/messages:send")
                        .header("Authorization", "Bearer " + bearer)
                        .contentType(MediaType.APPLICATION_JSON).body(message)
                        .retrieve().toBodilessEntity();
                jdbc.update("UPDATE push_subscriptions SET last_used_at = now() WHERE id = ?", device.id());
                sent++;
            } catch (RestClientResponseException e) {
                int status = e.getStatusCode().value();
                String body = e.getResponseBodyAsString();
                if (status == 404 || body.contains("UNREGISTERED")
                        || (status == 400 && body.contains("registration token"))) {
                    jdbc.update("DELETE FROM push_subscriptions WHERE id = ?", device.id()); // app uninstalled
                } else if (status == 429 || status >= 500) {
                    retry = "HTTP_" + status;
                } else if (status == 401) {
                    accessTokenExpires = Instant.EPOCH;
                    retry = "HTTP_401";
                } else {
                    log.warn("FCM rejected a message with HTTP {} for delivery {}", status, d.id());
                }
            } catch (ResourceAccessException e) {
                retry = "UNREACHABLE";
            }
        }
        if (sent > 0) return Outcome.sent();
        return retry != null ? Outcome.retry(retry) : Outcome.skipped("NO_DEVICE");
    }

    synchronized String accessToken() {
        Instant now = clock.instant();
        if (accessToken != null && now.isBefore(accessTokenExpires.minus(Duration.ofMinutes(5)))) {
            return accessToken;
        }
        String assertion;
        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).type(JOSEObjectType.JWT).build(),
                    new JWTClaimsSet.Builder().issuer(account.clientEmail()).audience(account.tokenUri())
                            .claim("scope", SCOPE).issueTime(Date.from(now))
                            .expirationTime(Date.from(now.plus(Duration.ofHours(1)))).build());
            jwt.sign(new RSASSASigner(account.key()));
            assertion = jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Couldn't sign the FCM token request");
        }
        LinkedMultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", assertion);
        JsonNode res = http.post().uri(account.tokenUri()).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form).retrieve().body(JsonNode.class);
        accessToken = res.path("access_token").asString();
        accessTokenExpires = now.plusSeconds(res.path("expires_in").asLong(3600));
        return accessToken;
    }
}
