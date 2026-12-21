package com.pocketwise.bank.service;

import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.config.BankProperties;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import java.time.Clock;
import java.time.Instant;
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
        Instant due = clock.instant().minus(props.scheduledSyncInterval());
        int ran = 0;
        for (UUID id : connections.findActiveIds(bank.provider().id())) {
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
        if (ran > 0) {
            log.info("Scheduled bank sync refreshed {} connection(s)", ran);
        }
    }
}
