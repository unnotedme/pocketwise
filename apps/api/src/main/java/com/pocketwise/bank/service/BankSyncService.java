package com.pocketwise.bank.service;

import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.account.repository.FinancialAccountRepository;
import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.entity.ConnectionStatus;
import com.pocketwise.bank.entity.FinancialConnection;
import com.pocketwise.category.rule.CategoryRuleService;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderModels.ProviderAccount;
import com.pocketwise.bank.provider.ProviderModels.ProviderTransaction;
import com.pocketwise.bank.provider.ProviderModels.SyncPage;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import com.pocketwise.common.time.UserDates;
import com.pocketwise.transaction.entity.Transaction;
import com.pocketwise.transaction.entity.TransactionDirection;
import com.pocketwise.transaction.entity.TransactionSource;
import com.pocketwise.transaction.entity.TransactionStatus;
import com.pocketwise.transaction.repository.TransactionRepository;
import com.pocketwise.transaction.service.TransactionDeletedEvent;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Pulls changes from the provider and applies them. Idempotent: the provider cursor only advances after a
 * successful apply, provider ids are unique per account, and a transaction the user deleted is never
 * re-imported. One sync per connection at a time (transaction-scoped advisory lock).
 *
 * <p>Deduplication rules: a posted transaction that replaces a pending one updates that row in place (keeping
 * the user's category, notes and sharing); a new bank transaction that matches exactly one transaction the user
 * entered on the same account (same direction and amount, dated 4 days before to 2 days after) is merged into it
 * rather than added again.
 */
@Service
public class BankSyncService {

    private static final Logger log = LoggerFactory.getLogger(BankSyncService.class);
    private static final int MAX_RESTARTS = 3;

    private final FinancialConnectionRepository connections;
    private final FinancialAccountRepository accounts;
    private final TransactionRepository transactions;
    private final UserRepository users;
    private final BankIntegration bank;
    private final UserDates dates;
    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final CategoryRuleService rules;

    public BankSyncService(FinancialConnectionRepository connections, FinancialAccountRepository accounts,
            TransactionRepository transactions, UserRepository users, BankIntegration bank, UserDates dates,
            JdbcTemplate jdbc, ApplicationEventPublisher events, Clock clock, CategoryRuleService rules) {
        this.rules = rules;
        this.connections = connections;
        this.accounts = accounts;
        this.transactions = transactions;
        this.users = users;
        this.bank = bank;
        this.dates = dates;
        this.jdbc = jdbc;
        this.events = events;
        this.clock = clock;
    }

    public record SyncResult(boolean ran, int added, int updated, int removed, int matched, ConnectionStatus status,
            String errorCode) {
        static SyncResult skipped(ConnectionStatus status) {
            return new SyncResult(false, 0, 0, 0, 0, status, null);
        }
    }

    @Transactional
    public SyncResult sync(UUID connectionId) {
        Boolean locked = jdbc.queryForObject("SELECT pg_try_advisory_xact_lock(?)", Boolean.class, lockKey(connectionId));
        FinancialConnection c = connections.findById(connectionId).orElse(null);
        if (c == null || !c.isLive()) {
            return SyncResult.skipped(c == null ? ConnectionStatus.REVOKED : c.getStatus());
        }
        if (!Boolean.TRUE.equals(locked)) {
            return SyncResult.skipped(c.getStatus());
        }
        BankDataProvider provider = bank.provider();
        Instant now = clock.instant();
        c.syncAttempted(now);
        String token = bank.cipher().open(c.sealedToken(), c.getId());
        try {
            Batch batch = fetch(provider, token, c.getSyncCursor());
            List<ProviderAccount> providerAccounts = batch.accounts.isEmpty() ? provider.accounts(token) : batch.accounts;
            User owner = users.findById(c.getOwnerUserId()).orElseThrow();
            LocalDate today = dates.today(owner.getTimezone());
            Map<String, FinancialAccount> byProviderId = upsertAccounts(c, providerAccounts, owner);
            Counts counts = apply(c, owner, batch, byProviderId, now);
            for (ProviderAccount pa : providerAccounts) {
                FinancialAccount a = byProviderId.get(pa.providerAccountId());
                if (a != null) {
                    a.bankBalance(pa.currentBalance(), pa.availableBalance(), today, now);
                }
            }
            c.synced(batch.cursor, now);
            return new SyncResult(true, counts.added, counts.updated, counts.removed, counts.matched, c.getStatus(), null);
        } catch (ProviderException e) {
            ConnectionStatus status = e.code() == ProviderException.Code.LOGIN_REQUIRED ? ConnectionStatus.NEEDS_REAUTH
                    : ConnectionStatus.ERROR;
            c.failed(status, e.code().name());
            log.info("Bank sync for connection {} stopped: {}", c.getId(), e.code());
            return new SyncResult(true, 0, 0, 0, 0, status, e.code().name());
        }
    }

    /** Creates accounts the provider reports for the first time, linked to this connection. */
    Map<String, FinancialAccount> upsertAccounts(FinancialConnection c, List<ProviderAccount> providerAccounts,
            User owner) {
        Map<String, FinancialAccount> byProviderId = new HashMap<>();
        for (FinancialAccount a : accounts.findByConnectionId(c.getId())) {
            byProviderId.put(a.getProviderAccountId(), a);
        }
        LocalDate today = dates.today(owner.getTimezone());
        Instant now = clock.instant();
        for (ProviderAccount pa : providerAccounts) {
            if (byProviderId.containsKey(pa.providerAccountId())) {
                continue;
            }
            FinancialAccount a = new FinancialAccount(c.getOwnerUserId(), truncate(pa.name(), 80), pa.type(),
                    pa.currency());
            String mask = pa.mask() != null && pa.mask().matches("^[0-9]{4}$") ? pa.mask() : null;
            a.setInstitution(truncate(c.getInstitutionName(), 80), mask);
            a.link(c.getId(), pa.providerAccountId());
            a.bankBalance(pa.currentBalance(), pa.availableBalance(), today, now);
            accounts.save(a);
            byProviderId.put(pa.providerAccountId(), a);
        }
        accounts.flush();
        return byProviderId;
    }

    private Batch fetch(BankDataProvider provider, String token, String startCursor) {
        for (int attempt = 0; ; attempt++) {
            Batch batch = new Batch();
            String cursor = startCursor;
            try {
                SyncPage page;
                do {
                    page = provider.sync(token, cursor);
                    batch.added.addAll(page.added());
                    batch.modified.addAll(page.modified());
                    batch.removed.addAll(page.removed());
                    if (!page.accounts().isEmpty()) {
                        batch.accounts = page.accounts();
                    }
                    cursor = page.nextCursor();
                } while (page.hasMore());
                batch.cursor = cursor;
                return batch;
            } catch (ProviderException e) {
                if (e.code() != ProviderException.Code.SYNC_RESTART || attempt >= MAX_RESTARTS) {
                    throw e;
                }
            }
        }
    }

    private Counts apply(FinancialConnection c, User owner, Batch batch, Map<String, FinancialAccount> byProviderId,
            Instant now) {
        Counts counts = new Counts();
        CategoryRuleService.Matcher matcher = rules.matcher(owner.getId());
        for (ProviderTransaction tx : batch.added) {
            FinancialAccount account = byProviderId.get(tx.providerAccountId());
            if (account != null) {
                importOne(owner, account, tx, now, counts, matcher);
            }
        }
        for (ProviderTransaction tx : batch.modified) {
            FinancialAccount account = byProviderId.get(tx.providerAccountId());
            if (account == null) {
                continue;
            }
            var existing = transactions.findByProviderId(account.getId(), tx.providerTransactionId());
            if (existing.isPresent()) {
                Transaction t = existing.get();
                t.updateFromBank(tx.providerTransactionId(), tx.amount(), direction(tx), tx.date(), status(tx),
                        tx.description());
                counts.updated++;
            } else {
                importOne(owner, account, tx, now, counts, matcher);
            }
        }
        List<UUID> accountIds = byProviderId.values().stream().map(FinancialAccount::getId).toList();
        for (String removedId : batch.removed) {
            if (accountIds.isEmpty()) {
                break;
            }
            for (Transaction t : transactions.findActiveByProviderId(accountIds, removedId)) {
                t.softDelete(now);
                events.publishEvent(new TransactionDeletedEvent(t.getOwnerUserId(), t.getId()));
                counts.removed++;
            }
        }
        transactions.flush();
        return counts;
    }

    private void importOne(User owner, FinancialAccount account, ProviderTransaction tx, Instant now, Counts counts,
            CategoryRuleService.Matcher matcher) {
        if (tx.amount().signum() <= 0
                || transactions.findByProviderId(account.getId(), tx.providerTransactionId()).isPresent()) {
            return; // already imported (or deleted by the user): never duplicate
        }
        TransactionDirection direction = direction(tx);
        TransactionStatus status = status(tx);
        if (tx.pendingTransactionId() != null) {
            var pending = transactions.findByProviderId(account.getId(), tx.pendingTransactionId());
            if (pending.isPresent()) {
                Transaction t = pending.get();
                if (t.isDeleted() && t.getStatus() == TransactionStatus.PENDING) {
                    t.restore(); // removed while pending, now it posted
                }
                t.updateFromBank(tx.providerTransactionId(), tx.amount(), direction, tx.date(), status, tx.description());
                counts.updated++;
                return;
            }
        }
        List<Transaction> candidates = transactions.findMatchCandidates(owner.getId(), account.getId(), direction,
                tx.amount().setScale(2), tx.date().minusDays(4), tx.date().plusDays(2));
        if (candidates.size() == 1) {
            candidates.getFirst().matchBank(tx.providerTransactionId(), tx.description(), status, now);
            counts.matched++;
            return;
        }
        Transaction t = new Transaction(owner.getId(), TransactionSource.BANK_IMPORT);
        String currency = tx.currency() == null ? account.getCurrency() : tx.currency();
        // The user's own rules win over the bank's category.
        UUID ruleCategory = matcher.categoryFor(tx.description(), direction.name());
        t.apply(account.getId(), null, ruleCategory != null ? ruleCategory : BankCategoryMapper.categoryFor(tx.category(), direction),
                truncate(tx.description(), 200), tx.amount(), currency, direction, tx.date(), status, null, null);
        t.importFromBank(tx.providerTransactionId(), tx.description());
        transactions.save(t);
        counts.added++;
    }

    private static TransactionDirection direction(ProviderTransaction tx) {
        return tx.outflow() ? TransactionDirection.DEBIT : TransactionDirection.CREDIT;
    }

    private static TransactionStatus status(ProviderTransaction tx) {
        return tx.pending() ? TransactionStatus.PENDING : TransactionStatus.POSTED;
    }

    private static String truncate(String s, int max) {
        String t = s == null || s.isBlank() ? "Bank transaction" : s.strip();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static long lockKey(UUID id) {
        return id.getMostSignificantBits() ^ id.getLeastSignificantBits();
    }

    private static final class Batch {
        final List<ProviderTransaction> added = new ArrayList<>();
        final List<ProviderTransaction> modified = new ArrayList<>();
        final List<String> removed = new ArrayList<>();
        List<ProviderAccount> accounts = List.of();
        String cursor;
    }

    private static final class Counts {
        int added;
        int updated;
        int removed;
        int matched;
    }
}
