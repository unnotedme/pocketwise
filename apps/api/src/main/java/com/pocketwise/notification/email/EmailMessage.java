package com.pocketwise.notification.email;

public record EmailMessage(String to, String subject, String textBody, String htmlBody) {}
