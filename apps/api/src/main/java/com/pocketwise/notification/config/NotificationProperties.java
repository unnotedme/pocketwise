package com.pocketwise.notification.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code schedulerEnabled}: generate reminders and deliver them in the background (off in tests, which drive
 * both directly). Push channels are off until their credentials are configured.
 */
@ConfigurationProperties("pocketwise.notifications")
public record NotificationProperties(
        boolean schedulerEnabled,
        Duration checkEvery,
        int maxAttempts,
        Fcm fcm,
        WebPush webPush) {

    public NotificationProperties {
        checkEvery = checkEvery == null ? Duration.ofHours(3) : checkEvery;
        maxAttempts = maxAttempts <= 0 ? 5 : maxAttempts;
        fcm = fcm == null ? new Fcm(null) : fcm;
        webPush = webPush == null ? new WebPush(null, null, null) : webPush;
    }

    /** {@code serviceAccountJson}: the Firebase service account JSON itself (from a secret), never a file in git. */
    public record Fcm(String serviceAccountJson) {
        public boolean configured() {
            return serviceAccountJson != null && !serviceAccountJson.isBlank();
        }

        @Override
        public String toString() {
            return "Fcm[configured=" + configured() + "]";
        }
    }

    /** VAPID keys, base64url: public = uncompressed P-256 point (65 bytes), private = 32-byte scalar. */
    public record WebPush(String publicKey, String privateKey, String subject) {
        public boolean configured() {
            return publicKey != null && !publicKey.isBlank() && privateKey != null && !privateKey.isBlank();
        }

        @Override
        public String toString() {
            return "WebPush[configured=" + configured() + ", subject=" + subject + "]";
        }
    }
}
