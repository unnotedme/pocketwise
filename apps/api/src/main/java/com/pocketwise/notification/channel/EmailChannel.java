package com.pocketwise.notification.channel;

import com.pocketwise.config.PocketwiseProperties;
import com.pocketwise.notification.email.EmailMessage;
import com.pocketwise.notification.email.EmailSender;
import com.pocketwise.notification.model.NotificationChannel;
import com.pocketwise.user.repository.UserRepository;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

/** Reminder emails, only to confirmed addresses, each with a link to change notification settings. */
@Component
public class EmailChannel implements ChannelSender {

    private final EmailSender sender;
    private final UserRepository users;
    private final PocketwiseProperties properties;

    public EmailChannel(EmailSender sender, UserRepository users, PocketwiseProperties properties) {
        this.sender = sender;
        this.users = users;
        this.properties = properties;
    }

    @Override
    public NotificationChannel channel() {
        return NotificationChannel.EMAIL;
    }

    @Override
    public boolean configured() {
        return true;
    }

    @Override
    public boolean hasTarget(UUID userId) {
        return users.findById(userId).map(u -> u.isActive() && u.isEmailVerified()).orElse(false);
    }

    @Override
    public Outcome send(Delivery d) {
        if (!d.emailVerified()) {
            return Outcome.skipped("EMAIL_NOT_VERIFIED");
        }
        String base = properties.webBaseUrl();
        String open = base + (d.link() == null ? "/dashboard" : d.link());
        String settings = base + "/settings#notifications";
        String text = "Hi " + d.displayName() + ",\n\n" + d.title() + "\n" + d.body() + "\n\nOpen Pocketwise: " + open
                + "\n\nChange which reminders you get: " + settings;
        String html = """
                <div style="background:#F7F6F0;padding:32px;font-family:Inter,Arial,sans-serif;color:#26352D">
                  <div style="max-width:480px;margin:0 auto;background:#FFFFFF;border-radius:16px;padding:32px;border:1px solid #E6E8E1">
                    <p style="font-size:20px;font-weight:600;color:#315641;margin:0 0 16px">Pocketwise</p>
                    <p>Hi %s,</p>
                    <p style="font-weight:600;margin:16px 0 4px">%s</p>
                    <p style="line-height:1.6;margin:0">%s</p>
                    <p style="margin:24px 0"><a href="%s" style="background:#315641;color:#FFFFFF;padding:12px 20px;border-radius:12px;text-decoration:none;display:inline-block">Open Pocketwise</a></p>
                    <p style="font-size:13px;color:#758078">You get this because reminders are on. <a href="%s" style="color:#315641">Change your notification settings</a>.</p>
                  </div>
                </div>
                """.formatted(HtmlUtils.htmlEscape(d.displayName()), HtmlUtils.htmlEscape(d.title()),
                HtmlUtils.htmlEscape(d.body()), HtmlUtils.htmlEscape(open), HtmlUtils.htmlEscape(settings));
        try {
            sender.send(new EmailMessage(d.email(), d.title(), text, html));
            return Outcome.sent();
        } catch (RuntimeException e) {
            return Outcome.retry("EMAIL_" + e.getClass().getSimpleName());
        }
    }
}
