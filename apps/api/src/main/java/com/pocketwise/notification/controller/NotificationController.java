package com.pocketwise.notification.controller;

import com.pocketwise.common.error.ApiException;
import com.pocketwise.notification.channel.ChannelSender;
import com.pocketwise.notification.channel.WebPushChannel;
import com.pocketwise.notification.dto.NotificationDtos.ChannelAvailability;
import com.pocketwise.notification.dto.NotificationDtos.NotificationPage;
import com.pocketwise.notification.dto.NotificationDtos.PreferencesRequest;
import com.pocketwise.notification.dto.NotificationDtos.PreferencesResponse;
import com.pocketwise.notification.dto.NotificationDtos.PushSubscriptionRequest;
import com.pocketwise.notification.dto.NotificationDtos.PushUnsubscribeRequest;
import com.pocketwise.notification.dto.NotificationDtos.TypePreference;
import com.pocketwise.notification.dto.NotificationDtos.UnreadCount;
import com.pocketwise.notification.dto.NotificationDtos.WebPushKey;
import com.pocketwise.notification.model.NotificationChannel;
import com.pocketwise.notification.model.NotificationType;
import com.pocketwise.notification.service.NotificationPreferenceService;
import com.pocketwise.notification.service.NotificationPreferenceService.Settings;
import com.pocketwise.notification.service.NotificationService;
import com.pocketwise.notification.service.PushSubscriptionService;
import com.pocketwise.security.CurrentUser;
import com.pocketwise.user.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Notifications")
public class NotificationController {

    private final NotificationService notifications;
    private final NotificationPreferenceService preferences;
    private final PushSubscriptionService push;
    private final List<ChannelSender> senders;
    private final WebPushChannel webPush;
    private final UserService users;

    public NotificationController(NotificationService notifications, NotificationPreferenceService preferences,
            PushSubscriptionService push, List<ChannelSender> senders, WebPushChannel webPush, UserService users) {
        this.notifications = notifications;
        this.preferences = preferences;
        this.push = push;
        this.senders = senders;
        this.webPush = webPush;
        this.users = users;
    }

    @GetMapping("/notifications")
    public NotificationPage list(@RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return notifications.list(CurrentUser.id(), unreadOnly, page, size);
    }

    @GetMapping("/notifications/unread-count")
    public UnreadCount unread() {
        return new UnreadCount(notifications.unreadCount(CurrentUser.id()));
    }

    @PostMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@PathVariable UUID id) {
        notifications.markRead(CurrentUser.id(), id);
    }

    @PostMapping("/notifications/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void readAll() {
        notifications.markAllRead(CurrentUser.id());
    }

    @GetMapping("/notification-preferences")
    public PreferencesResponse getPreferences() {
        return preferencesFor(CurrentUser.id());
    }

    @PutMapping("/notification-preferences")
    @Operation(summary = "Replace reminder settings and per-type channel switches")
    public PreferencesResponse putPreferences(@Valid @RequestBody PreferencesRequest body) {
        UUID userId = CurrentUser.id();
        if ((body.quietStart() == null) != (body.quietEnd() == null)) {
            throw ApiException.validation("Choose both a start and an end for quiet hours, or neither");
        }
        Map<NotificationType, Set<NotificationChannel>> current = preferences.enabled(userId);
        Map<NotificationType, Set<NotificationChannel>> next = new EnumMap<>(current);
        for (TypePreference p : body.preferences()) {
            EnumSet<NotificationChannel> on = EnumSet.noneOf(NotificationChannel.class);
            if (p.inApp()) on.add(NotificationChannel.IN_APP);
            if (p.email()) on.add(NotificationChannel.EMAIL);
            if (p.push()) on.add(NotificationChannel.PUSH);
            if (p.webPush()) on.add(NotificationChannel.WEB_PUSH);
            next.put(p.type(), on);
        }
        preferences.save(userId, new Settings(body.billLeadDays(), body.quietStart(), body.quietEnd()), next);
        return preferencesFor(userId);
    }

    @PostMapping("/push-subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Register this device (FCM token) or browser (Web Push subscription)")
    public void subscribe(@Valid @RequestBody PushSubscriptionRequest body) {
        push.register(CurrentUser.id(), body);
    }

    @DeleteMapping("/push-subscriptions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@Valid @RequestBody PushUnsubscribeRequest body) {
        push.unregister(CurrentUser.id(), body.kind(), body.token());
    }

    @GetMapping("/notifications/web-push-key")
    @Operation(summary = "VAPID public key for PushManager.subscribe (404 when web push isn't configured)")
    public WebPushKey webPushKey() {
        if (!webPush.configured()) {
            throw ApiException.notFound();
        }
        return new WebPushKey(webPush.publicKey());
    }

    private PreferencesResponse preferencesFor(UUID userId) {
        Settings s = preferences.settings(userId);
        Map<NotificationType, Set<NotificationChannel>> on = preferences.enabled(userId);
        boolean verified = users.requireActive(userId).isEmailVerified();
        ChannelAvailability channels = new ChannelAvailability(configured(NotificationChannel.EMAIL), verified,
                configured(NotificationChannel.PUSH), push.count(userId, "FCM") > 0,
                configured(NotificationChannel.WEB_PUSH), push.count(userId, "WEB_PUSH") > 0);
        List<TypePreference> list = new ArrayList<>();
        for (NotificationType t : NotificationType.values()) {
            Set<NotificationChannel> c = on.get(t);
            list.add(new TypePreference(t, t.label(), c.contains(NotificationChannel.IN_APP),
                    c.contains(NotificationChannel.EMAIL), c.contains(NotificationChannel.PUSH),
                    c.contains(NotificationChannel.WEB_PUSH)));
        }
        return new PreferencesResponse(s.billLeadDays(), s.quietStart(), s.quietEnd(), channels, list);
    }

    private boolean configured(NotificationChannel channel) {
        return senders.stream().anyMatch(x -> x.channel() == channel && x.configured());
    }
}
