package com.pocketwise.notification.email;

import com.pocketwise.common.web.LogSanitizer;
import com.pocketwise.config.PocketwiseProperties;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Transactional email through Resend's HTTPS API ({@code POCKETWISE_EMAIL_PROVIDER=resend}, RESEND_API_KEY). */
@Component
@ConditionalOnProperty(prefix = "pocketwise.email", name = "provider", havingValue = "resend")
public class ResendEmailSender implements EmailSender {

    private static final Logger log = LoggerFactory.getLogger(ResendEmailSender.class);

    private final RestClient http;
    private final PocketwiseProperties properties;

    @Autowired
    public ResendEmailSender(PocketwiseProperties properties, @Value("${pocketwise.email.resend-api-key:}") String apiKey,
            ObjectProvider<RestClient.Builder> builder) {
        this(properties, apiKey, builder.getIfAvailable(RestClient::builder), "https://api.resend.com");
    }

    ResendEmailSender(PocketwiseProperties properties, String apiKey, RestClient.Builder builder, String baseUrl) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("POCKETWISE_EMAIL_PROVIDER=resend needs RESEND_API_KEY");
        }
        this.properties = properties;
        this.http = builder.baseUrl(baseUrl).defaultHeader("Authorization", "Bearer " + apiKey.strip()).build();
    }

    @Override
    public void send(EmailMessage message) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("from", properties.email().from());
        body.put("to", List.of(message.to()));
        body.put("subject", message.subject());
        body.put("text", message.textBody());
        if (message.htmlBody() != null) body.put("html", message.htmlBody());
        try {
            http.post().uri("/emails").contentType(MediaType.APPLICATION_JSON).body(body).retrieve().toBodilessEntity();
            log.info("Sent email '{}' to {} via Resend", message.subject(), LogSanitizer.maskEmail(message.to()));
        } catch (RestClientResponseException e) {
            // Never log the response body: it can echo the recipient or content.
            throw new IllegalStateException("Resend rejected the email with HTTP " + e.getStatusCode().value());
        }
    }
}
