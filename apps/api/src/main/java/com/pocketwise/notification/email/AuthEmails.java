package com.pocketwise.notification.email;

import com.pocketwise.common.web.LogSanitizer;
import com.pocketwise.config.PocketwiseProperties;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Builds and sends account emails. Failures are logged (without the token) and never block the request. */
@Component
public class AuthEmails {

    private static final Logger log = LoggerFactory.getLogger(AuthEmails.class);

    private final EmailSender sender;
    private final PocketwiseProperties properties;

    public AuthEmails(EmailSender sender, PocketwiseProperties properties) {
        this.sender = sender;
        this.properties = properties;
    }

    public void sendVerification(String to, String displayName, String token) {
        String link = link("/verify-email", token);
        send(to, "Confirm your Pocketwise email",
                "Hi " + displayName + ",\n\nWelcome to Pocketwise! Confirm your email address with this link "
                        + "(valid for 24 hours):\n\n" + link + "\n\nIf you didn't create an account, you can ignore this email.",
                html(displayName, "Welcome to Pocketwise! Please confirm your email address. This link is valid for 24 hours.",
                        "Confirm email", link));
    }

    public void sendPasswordReset(String to, String displayName, String token) {
        String link = link("/reset-password", token);
        send(to, "Reset your Pocketwise password",
                "Hi " + displayName + ",\n\nUse this link to choose a new password (valid for 1 hour):\n\n" + link
                        + "\n\nIf you didn't ask for this, you can safely ignore this email.",
                html(displayName, "Use the button below to choose a new password. This link is valid for 1 hour. "
                        + "If you didn't ask for this, you can safely ignore this email.", "Reset password", link));
    }

    private void send(String to, String subject, String text, String html) {
        try {
            sender.send(new EmailMessage(to, subject, text, html));
        } catch (RuntimeException e) {
            log.warn("Could not send '{}' to {}: {}", subject, LogSanitizer.maskEmail(to), e.getClass().getSimpleName());
        }
    }

    private String link(String path, String token) {
        return properties.webBaseUrl() + path + "?token=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    private static String html(String name, String body, String cta, String link) {
        String safeLink = HtmlUtils.htmlEscape(link);
        return """
                <div style="background:#F7F6F0;padding:32px;font-family:Inter,Arial,sans-serif;color:#26352D">
                  <div style="max-width:480px;margin:0 auto;background:#FFFFFF;border-radius:16px;padding:32px;border:1px solid #E6E8E1">
                    <p style="font-size:20px;font-weight:600;color:#315641;margin:0 0 16px">Pocketwise</p>
                    <p>Hi %s,</p>
                    <p style="line-height:1.6">%s</p>
                    <p style="margin:24px 0"><a href="%s" style="background:#315641;color:#FFFFFF;padding:12px 20px;border-radius:12px;text-decoration:none;display:inline-block">%s</a></p>
                    <p style="font-size:13px;color:#758078">Or paste this link into your browser:<br>%s</p>
                  </div>
                </div>
                """.formatted(HtmlUtils.htmlEscape(name), HtmlUtils.htmlEscape(body), safeLink, cta, safeLink);
    }
}
