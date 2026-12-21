package com.pocketwise.notification.model;

/** Where a notification can appear. IN_APP is the notification list itself; the others are deliveries. */
public enum NotificationChannel {
    IN_APP,
    EMAIL,
    PUSH,
    WEB_PUSH;

    public boolean external() {
        return this != IN_APP;
    }
}
