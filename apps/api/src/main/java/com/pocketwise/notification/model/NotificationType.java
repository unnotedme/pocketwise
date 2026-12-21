package com.pocketwise.notification.model;

import static com.pocketwise.notification.model.NotificationChannel.EMAIL;
import static com.pocketwise.notification.model.NotificationChannel.IN_APP;
import static com.pocketwise.notification.model.NotificationChannel.PUSH;
import static com.pocketwise.notification.model.NotificationChannel.WEB_PUSH;

import java.util.EnumSet;
import java.util.Set;

/** Kinds of reminder, with the channels that are on until the user changes them. */
public enum NotificationType {
    BILL_DUE("Bills coming up", EnumSet.of(IN_APP, EMAIL, PUSH, WEB_PUSH)),
    BILL_PAST_DUE("Bills still open after their due date", EnumSet.of(IN_APP, EMAIL, PUSH, WEB_PUSH)),
    PAYDAY("Payday expected", EnumSet.of(IN_APP, PUSH, WEB_PUSH)),
    BUDGET_NEARING("Budget getting close", EnumSet.of(IN_APP)),
    BUDGET_OVER("Budget went over", EnumSet.of(IN_APP, PUSH, WEB_PUSH)),
    BANK_ATTENTION("A bank connection needs you", EnumSet.of(IN_APP, EMAIL)),
    HOUSEHOLD_INVITATION("Household invitations", EnumSet.of(IN_APP, PUSH, WEB_PUSH));

    private final String label;
    private final Set<NotificationChannel> defaults;

    NotificationType(String label, Set<NotificationChannel> defaults) {
        this.label = label;
        this.defaults = defaults;
    }

    public String label() {
        return label;
    }

    public boolean onByDefault(NotificationChannel channel) {
        return defaults.contains(channel);
    }
}
