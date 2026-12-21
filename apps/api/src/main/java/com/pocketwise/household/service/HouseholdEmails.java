package com.pocketwise.household.service;

import com.pocketwise.common.web.LogSanitizer;
import com.pocketwise.config.PocketwiseProperties;
import com.pocketwise.notification.email.EmailMessage;
import com.pocketwise.notification.email.EmailSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/**
 * Invitation email. It carries no token: the invitee accepts in the app after signing in with this
 * (verified) address, so a forwarded email can't be used by someone else.
 */
@Component
public class HouseholdEmails {

    private static final Logger log = LoggerFactory.getLogger(HouseholdEmails.class);

    private final EmailSender sender;
    private final PocketwiseProperties properties;

    public HouseholdEmails(EmailSender sender, PocketwiseProperties properties) {
        this.sender = sender;
        this.properties = properties;
    }

    public void sendInvitation(String to, String inviterName, String householdName) {
        String link = properties.webBaseUrl() + "/household";
        String subject = inviterName + " invited you to a household on Pocketwise";
        String text = "Hi,\n\n" + inviterName + " invited you to join \"" + householdName + "\" on Pocketwise, "
                + "to plan shared bills and budgets together. Your private spending stays private.\n\n"
                + "Sign in (or create an account) with this email address, then accept the invitation:\n\n" + link
                + "\n\nThe invitation expires in 14 days. If you weren't expecting it, you can ignore this email.";
        String html = """
                <div style="background:#F7F6F0;padding:32px;font-family:Inter,Arial,sans-serif;color:#26352D">
                  <div style="max-width:480px;margin:0 auto;background:#FFFFFF;border-radius:16px;padding:32px;border:1px solid #E6E8E1">
                    <p style="font-size:20px;font-weight:600;color:#315641;margin:0 0 16px">Pocketwise</p>
                    <p style="line-height:1.6"><strong>%s</strong> invited you to join <strong>%s</strong>, to plan shared bills and budgets together. Your private spending stays private.</p>
                    <p style="line-height:1.6">Sign in (or create an account) with this email address, then accept the invitation. It expires in 14 days.</p>
                    <p style="margin:24px 0"><a href="%s" style="background:#315641;color:#FFFFFF;padding:12px 20px;border-radius:12px;text-decoration:none;display:inline-block">Open Pocketwise</a></p>
                    <p style="font-size:13px;color:#758078">If you weren't expecting this, you can ignore this email.</p>
                  </div>
                </div>
                """.formatted(HtmlUtils.htmlEscape(inviterName), HtmlUtils.htmlEscape(householdName),
                HtmlUtils.htmlEscape(link));
        try {
            sender.send(new EmailMessage(to, subject, text, html));
        } catch (RuntimeException e) {
            log.warn("Could not send household invitation to {}: {}", LogSanitizer.maskEmail(to), e.getClass().getSimpleName());
        }
    }
}
