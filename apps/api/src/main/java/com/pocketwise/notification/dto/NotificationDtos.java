package com.pocketwise.notification.dto;

import com.pocketwise.notification.model.NotificationType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public final class NotificationDtos {

    private NotificationDtos() {}

    /** {@code link}: an app path such as "/bills". */
    public record NotificationResponse(UUID id, NotificationType type, String title, String body, String link,
            Instant createdAt, boolean read) {}

    public record NotificationPage(List<NotificationResponse> items, int page, int size, long totalItems,
            int totalPages, long unreadCount) {}

    public record UnreadCount(long unreadCount) {}

    /** One row of switches. A channel shown as unavailable can't be switched on. */
    public record TypePreference(@NotNull NotificationType type, String label, boolean inApp, boolean email,
            boolean push, boolean webPush) {}

    /** What this server and this user can receive: push needs a registered device, email a confirmed address. */
    public record ChannelAvailability(boolean email, boolean emailVerified, boolean push, boolean pushDevices,
            boolean webPush, boolean webPushBrowsers) {}

    public record PreferencesResponse(int billLeadDays, LocalTime quietStart, LocalTime quietEnd,
            ChannelAvailability channels, List<TypePreference> preferences) {}

    /** Quiet hours: both times or neither. */
    public record PreferencesRequest(
            @Min(0) @Max(14) int billLeadDays,
            LocalTime quietStart,
            LocalTime quietEnd,
            @NotNull @Size(max = 20) List<@Valid TypePreference> preferences) {}

    /** {@code kind} FCM: {@code token} is the device registration token. WEB_PUSH: the browser's subscription. */
    public record PushSubscriptionRequest(
            @NotNull @Pattern(regexp = "FCM|WEB_PUSH") String kind,
            @NotBlank @Size(max = 1000) String token,
            @Size(max = 200) String p256dh,
            @Size(max = 100) String auth,
            @NotNull @Pattern(regexp = "IOS|ANDROID|WEB") String platform) {}

    public record PushUnsubscribeRequest(@NotNull @Pattern(regexp = "FCM|WEB_PUSH") String kind,
            @NotBlank @Size(max = 1000) String token) {}

    public record WebPushKey(String publicKey) {}
}
