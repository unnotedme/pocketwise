package com.pocketwise.bank.service;

import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.config.BankProperties;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background refresh for providers that don't push every change. Each connection syncs at most once per
 * interval (based on its last attempt) and holds a per-connection lock, so overlapping runs or instances
 * don't double-process.
 */
@Component
public class BankSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(BankSyncScheduler.class);

    /** How long after connecting we keep checking for the first transactions and then the older history. */
    static final Duration NEW_CONNECTION = Duration.ofMinutes(15);

    private final BankProperties props;
    private final BankIntegration bank;
    private final FinancialConnectionRepository connections;
    private final BankSyncService sync;
    private final Clock clock;

    public BankSyncScheduler(BankProperties props, BankIntegration bank, FinancialConnectionRepository connections,
            BankSyncService sync, Clock clock) {
        this.props = props;
        this.bank = bank;
        this.connections = connections;
        this.sync = sync;
        this.clock = clock;
    }

    @Scheduled(initialDelayString = "PT5M", fixedDelayString = "${pocketwise.bank.scheduled-sync-check:PT15M}")
    public void run() {
        if (!props.scheduledSyncEnabled() || !bank.enabled()) {
            return;
        }
        int ran = syncDue(connections.findActiveIds(bank.provider().id()), clock.instant().minus(props.scheduledSyncInterval()));
        if (ran > 0) {
            log.info("Scheduled bank sync refreshed {} connection(s)", ran);
        }
    }

    /**
     * A provider needs from seconds to a few minutes to prepare a newly connected bank, and says nothing if webhooks
     * aren't set up. Check often at first, so transactions don't wait for the next regular sync.
     */
    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "PT30S")
    public void runNewConnections() {
        if (!props.scheduledSyncEnabled() || !bank.enabled() || bank.provider().isMock()) {
            return;
        }
        Instant now = clock.instant();
        syncDue(connections.findActiveIdsConnectedSince(bank.provider().id(), now.minus(NEW_CONNECTION)), now.minusSeconds(25));
    }

    private int syncDue(List<UUID> ids, Instant due) {
        int ran = 0;
        for (UUID id : ids) {
            var c = connections.findById(id).orElse(null);
            if (c == null || (c.getLastSyncAttemptAt() != null && c.getLastSyncAttemptAt().isAfter(due))) {
                continue;
            }
            try {
                if (sync.sync(id).ran()) {
                    ran++;
                }
            } catch (RuntimeException e) {
                log.warn("Scheduled sync for connection {} failed: {}", id, e.getClass().getSimpleName());
            }
        }
        return ran;
    }
}
