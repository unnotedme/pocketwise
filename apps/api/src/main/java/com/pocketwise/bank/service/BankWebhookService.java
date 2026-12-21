package com.pocketwise.bank.service;

import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderModels.WebhookNotice;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import com.pocketwise.bank.entity.ConnectionStatus;
import com.pocketwise.common.crypto.SecureTokens;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verified, idempotent webhook handling. The raw body is checked against the provider's signature before
 * anything is read from it; a delivery with an identical body is processed once (unique SHA-256). Syncs run
 * in the background so the provider gets a quick 200.
 */
@Service
public class BankWebhookService {

    private static final Logger log = LoggerFactory.getLogger(BankWebhookService.class);

    private final BankIntegration bank;
    private final FinancialConnectionRepository connections;
    private final BankSyncService sync;
    private final BankConnectionService connectionService;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final TaskExecutor executor;
    private final Clock clock;

    public BankWebhookService(BankIntegration bank, FinancialConnectionRepository connections, BankSyncService sync,
            BankConnectionService connectionService, JdbcTemplate jdbc, TransactionTemplate tx,
            @Qualifier("applicationTaskExecutor") TaskExecutor executor, Clock clock) {
        this.bank = bank;
        this.connections = connections;
        this.sync = sync;
        this.connectionService = connectionService;
        this.jdbc = jdbc;
        this.tx = tx;
        this.executor = executor;
        this.clock = clock;
    }

    /** {@code providerPath}: the provider named in the URL, e.g. "plaid". Unknown or disabled → 404. */
    public void handle(String providerPath, String rawBody, Map<String, String> headers) {
        if (!bank.enabled() || !bank.provider().id().equalsIgnoreCase(providerPath)) {
            throw ApiException.notFound();
        }
        BankDataProvider provider = bank.provider();
        Optional<WebhookNotice> parsed;
        try {
            parsed = provider.parseWebhook(rawBody, headers);
        } catch (ProviderException e) {
            log.warn("Rejected {} webhook: {}", provider.id(), e.getMessage());
            throw new ApiException(ErrorCode.UNAUTHENTICATED, "Webhook verification failed");
        }
        if (parsed.isEmpty()) {
            throw ApiException.notFound();
        }
        WebhookNotice notice = parsed.get();
        String hash = SecureTokens.sha256Hex(rawBody);
        UUID eventId = UUID.randomUUID();
        int inserted = jdbc.update("""
                INSERT INTO webhook_events (id, provider, payload_sha256, event_type, provider_item_id, status, received_at)
                VALUES (?, ?, ?, ?, ?, 'RECEIVED', ?) ON CONFLICT (provider, payload_sha256) DO NOTHING
                """, eventId, provider.id(), hash, truncate(notice.eventType()), notice.itemId(),
                java.sql.Timestamp.from(clock.instant()));
        if (inserted == 0) {
            return; // duplicate delivery
        }
        Optional<UUID> connectionId = notice.itemId() == null ? Optional.empty()
                : connections.findByProviderAndProviderItemId(provider.id(), notice.itemId())
                        .filter(c -> c.isLive()).map(c -> c.getId());
        String outcome = connectionId.isEmpty() || notice.action() == WebhookNotice.Action.IGNORE ? "IGNORED" : "PROCESSED";
        connectionId.ifPresent(id -> act(id, notice.action()));
        jdbc.update("UPDATE webhook_events SET status = ?, processed_at = ? WHERE id = ?", outcome,
                java.sql.Timestamp.from(clock.instant()), eventId);
    }

    private void act(UUID connectionId, WebhookNotice.Action action) {
        switch (action) {
            case SYNC -> executor.execute(() -> runSync(connectionId));
            case NEEDS_REAUTH -> tx.executeWithoutResult(s -> connections.findById(connectionId)
                    .ifPresent(c -> c.failed(ConnectionStatus.NEEDS_REAUTH, "LOGIN_REQUIRED")));
            case REPAIRED -> {
                tx.executeWithoutResult(s -> connections.findById(connectionId).ifPresent(c -> c.repaired()));
                executor.execute(() -> runSync(connectionId));
            }
            case REVOKED -> connectionService.revokedByProvider(connectionId);
            case IGNORE -> { }
        }
    }

    private void runSync(UUID connectionId) {
        try {
            sync.sync(connectionId);
        } catch (RuntimeException e) {
            log.warn("Background sync for connection {} failed: {}", connectionId, e.getClass().getSimpleName());
        }
    }

    private static String truncate(String s) {
        return s == null ? "UNKNOWN" : s.length() <= 80 ? s : s.substring(0, 80);
    }
}
