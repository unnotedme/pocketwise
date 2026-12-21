package com.pocketwise.notification.email;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.pocketwise.config.PocketwiseProperties;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** Resend's API against a mock server. Not verified against the real service (needs an API key and domain). */
class ResendEmailSenderTest {

    PocketwiseProperties props() {
        PocketwiseProperties p = Mockito.mock(PocketwiseProperties.class, Mockito.RETURNS_DEEP_STUBS);
        Mockito.when(p.email().from()).thenReturn("Pocketwise <hello@pocketwise.example>");
        return p;
    }

    @Test
    void postsTheEmailWithTheApiKey() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.resend.test/emails")).andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer re_test_123"))
                .andExpect(jsonPath("$.to[0]").value("alex@example.com"))
                .andExpect(jsonPath("$.from").value("Pocketwise <hello@pocketwise.example>"))
                .andExpect(jsonPath("$.subject").value("Hydro is due tomorrow"))
                .andExpect(jsonPath("$.html").value("<p>Hi</p>"))
                .andRespond(withSuccess("{\"id\":\"abc\"}", MediaType.APPLICATION_JSON));
        new ResendEmailSender(props(), "re_test_123", builder, "https://api.resend.test")
                .send(new EmailMessage("alex@example.com", "Hydro is due tomorrow", "Hi", "<p>Hi</p>"));
        server.verify();
    }

    @Test
    void rejectionsBecomeErrorsWithoutTheResponseBody() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://api.resend.test/emails"))
                .andRespond(withStatus(HttpStatus.UNPROCESSABLE_CONTENT).body("{\"message\":\"alex@example.com invalid\"}"));
        var sender = new ResendEmailSender(props(), "re_test_123", builder, "https://api.resend.test");
        assertThatThrownBy(() -> sender.send(new EmailMessage("alex@example.com", "S", "T", null)))
                .hasMessage("Resend rejected the email with HTTP 422")
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain("alex@"));
    }

    @Test
    void needsAnApiKey() {
        assertThatThrownBy(() -> new ResendEmailSender(props(), " ", RestClient.builder(), "https://x"))
                .isInstanceOf(IllegalStateException.class);
    }
}
