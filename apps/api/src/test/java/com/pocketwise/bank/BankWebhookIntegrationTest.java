package com.pocketwise.bank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderModels.ExchangedItem;
import com.pocketwise.bank.provider.ProviderModels.LinkToken;
import com.pocketwise.bank.provider.ProviderModels.ProviderAccount;
import com.pocketwise.bank.provider.ProviderModels.SyncPage;
import com.pocketwise.bank.provider.ProviderModels.WebhookNotice;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import com.pocketwise.bank.service.BankConnectionService;
import com.pocketwise.bank.service.BankSyncService;
import com.pocketwise.bank.service.BankWebhookService;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.support.IntegrationTest;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Webhook handling with a stand-in provider whose "signature" is a header value, so the service's own rules
 * (verification first, idempotency, actions) are exercised against the real database.
 */
@IntegrationTest
class BankWebhookIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired FinancialConnectionRepository connections;
    @Autowired BankSyncService sync;
    @Autowired BankConnectionService connectionService;
    @Autowired TransactionTemplate tx;
    @Autowired BankIntegration bank;

    BankWebhookService webhooks;
    String connectionId;
    String itemId;

    /** Accepts a body only with header {@code x-test-signature: ok}; the body is "TYPE itemId ACTION". */
    static final class SignedStub implements BankDataProvider {
        public String id() { return "MOCK"; }
        public String label() { return "stub"; }
        public boolean isMock() { return true; }
        public LinkToken createLinkToken(UUID userId, String accessToken) { throw new UnsupportedOperationException(); }
        public ExchangedItem exchange(String publicToken) { throw new UnsupportedOperationException(); }
        public List<ProviderAccount> accounts(String accessToken) { throw new UnsupportedOperationException(); }
        public SyncPage sync(String accessToken, String cursor) { throw new UnsupportedOperationException(); }
        public void remove(String accessToken) { }
        public Optional<WebhookNotice> parseWebhook(String rawBody, Map<String, String> headers) {
            if (!"ok".equals(headers.get("x-test-signature"))) {
                throw new ProviderException(ProviderException.Code.BAD_SIGNATURE, "bad");
            }
            String[] parts = rawBody.split(" ");
            return Optional.of(new WebhookNotice(parts[0], parts[1], WebhookNotice.Action.valueOf(parts[2])));
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        String email = "hook-" + UUID.randomUUID() + "@example.com";
        String reg = mvc.perform(post("/api/v1/auth/register").header("X-Client-Type", "mobile")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"email":"%s","password":"correct-horse-battery","displayName":"Hook","acceptTerms":true}
                        """.formatted(email))).andReturn().getResponse().getContentAsString();
        String userId = JsonPath.read(reg, "$.user.id");
        String token = JsonPath.read(reg, "$.accessToken");
        jdbc.update("UPDATE users SET email_verified_at = now() WHERE id = ?::uuid", userId);
        String connection = mvc.perform(post("/api/v1/bank/connections").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"publicToken\":\"mock-public-h\",\"consent\":true}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        connectionId = JsonPath.read(connection, "$.id");
        itemId = jdbc.queryForObject("SELECT provider_item_id FROM financial_connections WHERE id = ?::uuid",
                String.class, connectionId);
        BankIntegration stubbed = new BankIntegration(new SignedStub(), bank.cipher());
        webhooks = new BankWebhookService(stubbed, connections, sync, connectionService, jdbc, tx,
                new SyncTaskExecutor(), Clock.systemUTC());
    }

    String connectionStatus() {
        return jdbc.queryForObject("SELECT status FROM financial_connections WHERE id = ?::uuid", String.class,
                connectionId);
    }

    int events(String body) {
        return jdbc.queryForObject("SELECT count(*) FROM webhook_events WHERE provider = 'MOCK' AND provider_item_id = ?",
                Integer.class, itemId);
    }

    @Test
    void unsignedDeliveriesAreRejectedBeforeAnythingIsRecorded() {
        assertThatThrownBy(() -> webhooks.handle("mock", "ITEM:ERROR " + itemId + " NEEDS_REAUTH",
                Map.of("x-test-signature", "forged"))).isInstanceOf(ApiException.class);
        assertThat(events(null)).isZero();
        assertThat(connectionStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void aRepeatedDeliveryIsProcessedOnce() {
        String body = "ITEM:ERROR " + itemId + " NEEDS_REAUTH";
        webhooks.handle("mock", body, Map.of("x-test-signature", "ok"));
        assertThat(connectionStatus()).isEqualTo("NEEDS_REAUTH");

        jdbc.update("UPDATE financial_connections SET status = 'ACTIVE', last_error_code = NULL WHERE id = ?::uuid",
                connectionId);
        webhooks.handle("mock", body, Map.of("x-test-signature", "ok"));
        assertThat(connectionStatus()).isEqualTo("ACTIVE"); // the duplicate changed nothing
        assertThat(events(null)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM webhook_events WHERE provider_item_id = ?", String.class,
                itemId)).isEqualTo("PROCESSED");
    }

    @Test
    void syncAndRevokeNotices() {
        webhooks.handle("mock", "TRANSACTIONS:SYNC_UPDATES_AVAILABLE " + itemId + " SYNC",
                Map.of("x-test-signature", "ok"));
        assertThat(jdbc.queryForObject("SELECT last_sync_attempt_at IS NOT NULL FROM financial_connections WHERE id = ?::uuid",
                Boolean.class, connectionId)).isTrue();

        webhooks.handle("mock", "ITEM:USER_PERMISSION_REVOKED " + itemId + " REVOKED", Map.of("x-test-signature", "ok"));
        assertThat(connectionStatus()).isEqualTo("REVOKED");
        assertThat(jdbc.queryForObject("SELECT encrypted_access_token IS NULL FROM financial_connections WHERE id = ?::uuid",
                Boolean.class, connectionId)).isTrue();
    }

    @Test
    void noticesForUnknownItemsAreRecordedAsIgnored() {
        webhooks.handle("mock", "TRANSACTIONS:SYNC_UPDATES_AVAILABLE someone-else SYNC", Map.of("x-test-signature", "ok"));
        assertThat(jdbc.queryForObject("SELECT status FROM webhook_events WHERE provider_item_id = 'someone-else'",
                String.class)).isEqualTo("IGNORED");
        assertThatThrownBy(() -> webhooks.handle("plaid", "x y SYNC", Map.of("x-test-signature", "ok")))
                .isInstanceOf(ApiException.class);
    }
}
