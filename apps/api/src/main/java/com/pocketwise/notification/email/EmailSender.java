package com.pocketwise.notification.email;

/** Port for transactional email. Adapters: SMTP (dev → Mailpit), Resend (planned). */
public interface EmailSender {

    void send(EmailMessage message);
}
