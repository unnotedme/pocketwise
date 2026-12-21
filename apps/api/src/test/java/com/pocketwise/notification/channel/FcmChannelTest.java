package com.pocketwise.notification.channel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.pocketwise.notification.channel.ChannelSender.Delivery;
import com.pocketwise.notification.channel.ChannelSender.Status;
import com.pocketwise.notification.config.NotificationProperties;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** FCM HTTP v1 against a mock server. Not verified against real Firebase (needs a project and service account). */
class FcmChannelTest {

    static final UUID USER = UUID.randomUUID();
    static final UUID DEVICE = UUID.randomUUID();

    ObjectMapper json = JsonMapper.builder().build();
    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    MockRestServiceServer server;
    FcmChannel channel;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair kp = gen.generateKeyPair();
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(kp.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        String account = """
                {"type":"service_account","project_id":"pocketwise-test","client_email":"push@pocketwise-test.iam.gserviceaccount.com",
                 "private_key":"%s","token_uri":"https://oauth2.googleapis.com/token"}
                """.formatted(pem.replace("\n", "\\n"));
        var props = new NotificationProperties(false, null, 0, new NotificationProperties.Fcm(account), null);
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        channel = new FcmChannel(props, jdbc, json, Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC),
                builder.build(), "https://fcm.googleapis.com");
        when(jdbc.query(anyString(), any(RowMapper.class), eq(USER))).thenAnswer(inv -> {
            RowMapper<Object> mapper = inv.getArgument(1);
            java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
            when(rs.getObject(1, UUID.class)).thenReturn(DEVICE);
            when(rs.getString(2)).thenReturn("device-token-1");
            return List.of(mapper.mapRow(rs, 0));
        });
    }

    Delivery delivery() {
        return new Delivery(UUID.randomUUID(), UUID.randomUUID(), USER, "BILL_DUE", "Hydro is due tomorrow",
                "$84.12 due Mon, Dec 21.", "/bills", "a@example.com", "Alex", true);
    }

    void expectToken() {
        server.expect(requestTo("https://oauth2.googleapis.com/token")).andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer")))
                .andRespond(withSuccess("{\"access_token\":\"ya29.test\",\"expires_in\":3600}", MediaType.APPLICATION_JSON));
    }

    @Test
    void sendsAnHttpV1MessageWithACachedAccessToken() {
        expectToken();
        for (int i = 0; i < 2; i++) {
            server.expect(requestTo("https://fcm.googleapis.com/v1/projects/pocketwise-test/messages:send"))
                    .andExpect(header("Authorization", "Bearer ya29.test"))
                    .andExpect(jsonPath("$.message.token").value("device-token-1"))
                    .andExpect(jsonPath("$.message.notification.title").value("Hydro is due tomorrow"))
                    .andExpect(jsonPath("$.message.data.link").value("/bills"))
                    .andRespond(withSuccess("{\"name\":\"projects/pocketwise-test/messages/1\"}", MediaType.APPLICATION_JSON));
        }
        assertThat(channel.send(delivery()).status()).isEqualTo(Status.SENT);
        assertThat(channel.send(delivery()).status()).isEqualTo(Status.SENT); // token reused, no second OAuth call
        server.verify();
    }

    @Test
    void unregisteredDeviceIsForgotten() {
        expectToken();
        server.expect(requestTo("https://fcm.googleapis.com/v1/projects/pocketwise-test/messages:send"))
                .andRespond(withStatus(HttpStatus.NOT_FOUND).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"status\":\"NOT_FOUND\",\"details\":[{\"errorCode\":\"UNREGISTERED\"}]}}"));
        assertThat(channel.send(delivery()).status()).isEqualTo(Status.SKIPPED);
        verify(jdbc).update("DELETE FROM push_subscriptions WHERE id = ?", DEVICE);
    }

    @Test
    void serverErrorsAreRetried() {
        expectToken();
        server.expect(requestTo("https://fcm.googleapis.com/v1/projects/pocketwise-test/messages:send"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        var outcome = channel.send(delivery());
        assertThat(outcome.status()).isEqualTo(Status.RETRY);
        assertThat(outcome.code()).isEqualTo("HTTP_503");
    }

    @Test
    void badServiceAccountFailsAtStartupWithoutEchoingIt() {
        var props = new NotificationProperties(false, Duration.ofHours(1), 5,
                new NotificationProperties.Fcm("{\"private_key\":\"secret-value-xyz\"}"), null);
        try {
            new FcmChannel(props, jdbc, json, Clock.systemUTC(), RestClient.create(), "https://fcm.googleapis.com");
        } catch (IllegalStateException e) {
            assertThat(e.getMessage()).doesNotContain("secret-value-xyz");
            return;
        }
        throw new AssertionError("expected failure");
    }
}
