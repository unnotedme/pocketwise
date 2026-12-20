package com.pocketwise.support;

import com.pocketwise.notification.email.EmailMessage;
import com.pocketwise.notification.email.EmailSender;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Test double that records outgoing email so tests can follow verification/reset links. */
public class CapturingEmailSender implements EmailSender {

    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_\\-%]+)");
    private final List<EmailMessage> sent = new CopyOnWriteArrayList<>();

    @Override
    public void send(EmailMessage message) {
        sent.add(message);
    }

    public List<EmailMessage> sentTo(String email) {
        return sent.stream().filter(m -> m.to().equalsIgnoreCase(email)).toList();
    }

    public Optional<String> lastTokenFor(String email, String subjectContains) {
        List<EmailMessage> matches = sentTo(email).stream().filter(m -> m.subject().contains(subjectContains)).toList();
        if (matches.isEmpty()) {
            return Optional.empty();
        }
        Matcher m = TOKEN.matcher(matches.get(matches.size() - 1).textBody());
        return m.find() ? Optional.of(java.net.URLDecoder.decode(m.group(1), java.nio.charset.StandardCharsets.UTF_8)) : Optional.empty();
    }

    public void clear() {
        sent.clear();
    }
}
