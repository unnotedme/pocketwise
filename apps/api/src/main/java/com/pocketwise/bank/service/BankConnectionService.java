package com.pocketwise.bank.service;

import com.pocketwise.account.dto.AccountResponse;
import com.pocketwise.account.entity.FinancialAccount;
import com.pocketwise.account.repository.FinancialAccountRepository;
import com.pocketwise.account.service.AccountService;
import com.pocketwise.audit.service.AuditAction;
import com.pocketwise.audit.service.AuditService;
import com.pocketwise.bank.config.BankIntegration;
import com.pocketwise.bank.config.BankProperties;
import com.pocketwise.bank.dto.BankDtos.BankStatusResponse;
import com.pocketwise.bank.dto.BankDtos.ConnectionResponse;
import com.pocketwise.bank.dto.BankDtos.LinkTokenResponse;
import com.pocketwise.bank.dto.BankDtos.SyncResponse;
import com.pocketwise.bank.entity.ConnectionStatus;
import com.pocketwise.bank.entity.FinancialConnection;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderModels.ExchangedItem;
import com.pocketwise.bank.provider.ProviderModels.LinkToken;
import com.pocketwise.bank.provider.mock.MockBankDataProvider;
import com.pocketwise.bank.repository.FinancialConnectionRepository;
import com.pocketwise.bank.service.BankSyncService.SyncResult;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;
import com.pocketwise.transaction.entity.Transaction;
import com.pocketwise.transaction.entity.TransactionSource;
import com.pocketwise.transaction.repository.TransactionRepository;
import com.pocketwise.transaction.service.TransactionDeletedEvent;
import com.pocketwise.user.entity.ConsentType;
import com.pocketwise.user.entity.User;
import com.pocketwise.user.service.UserService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Connecting, listing, repairing and disconnecting bank connections. Bank access needs a verified email
 * (PRD A4) and explicit consent, recorded in {@code user_consents}; disconnecting the last connection records
 * the consent as withdrawn. Provider tokens never leave the server.
 */
@Service
public class BankConnectionService {

    public static final String CONSENT_VERSION = "2026-12";
    private static final Logger log = LoggerFactory.getLogger(BankConnectionService.class);

    private final FinancialConnectionRepository connections;
    private final FinancialAccountRepository accountRepository;
    private final AccountService accounts;
    private final TransactionRepository transactions;
    private final BankSyncService sync;
    private final BankIntegration bank;
    private final BankProperties props;
    private final UserService users;
    private final AuditService audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public BankConnectionService(FinancialConnectionRepository connections, FinancialAccountRepository accountRepository,
            AccountService accounts, TransactionRepository transactions, BankSyncService sync, BankIntegration bank,
            BankProperties props, UserService users, AuditService audit, ApplicationEventPublisher events, Clock clock) {
        this.connections = connections;
        this.accountRepository = accountRepository;
        this.accounts = accounts;
        this.transactions = transactions;
        this.sync = sync;
        this.bank = bank;
        this.props = props;
        this.users = users;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public BankStatusResponse status(UUID userId) {
        User user = users.requireActive(userId);
        int count = connections.findLiveForOwner(userId).size();
        if (!bank.enabled()) {
            return new BankStatusResponse(false, null, null, false, user.isEmailVerified(), count,
                    props.maxConnectionsPerUser());
        }
        BankDataProvider p = bank.provider();
        return new BankStatusResponse(true, p.id(), p.label(), p.isMock(), user.isEmailVerified(), count,
                props.maxConnectionsPerUser());
    }

    @Transactional(readOnly = true)
    public LinkTokenResponse linkToken(UUID userId, UUID connectionId) {
        User user = requireVerified(userId);
        BankDataProvider p = bank.provider();
        String accessToken = null;
        if (connectionId != null) {
            FinancialConnection c = requireLive(userId, connectionId);
            accessToken = bank.cipher().open(c.sealedToken(), c.getId());
        } else if (connections.findLiveForOwner(userId).size() >= props.maxConnectionsPerUser()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "You can connect up to " + props.maxConnectionsPerUser() + " banks. Disconnect one to add another.");
        }
        String updateToken = accessToken;
        LinkToken token = call(() -> p.createLinkToken(user.getId(), updateToken));
        return new LinkTokenResponse(token.token(), token.expiresAt(), p.id(), p.isMock());
    }

    @Transactional
    public ConnectionResponse connect(UUID userId, String publicToken, String ip) {
        requireVerified(userId);
        BankDataProvider p = bank.provider();
        if (connections.findLiveForOwner(userId).size() >= props.maxConnectionsPerUser()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "You can connect up to " + props.maxConnectionsPerUser() + " banks. Disconnect one to add another.");
        }
        ExchangedItem item = call(() -> p.exchange(publicToken.strip()));
        if (connections.findByProviderAndProviderItemId(p.id(), item.itemId()).isPresent()) {
            throw new ApiException(ErrorCode.ALREADY_EXISTS, "This bank login is already connected.");
        }
        FinancialConnection c = new FinancialConnection(userId, p.id(), item.itemId(), item.institutionName());
        c.storeToken(bank.cipher().seal(item.accessToken(), c.getId()));
        try {
            connections.saveAndFlush(c);
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(ErrorCode.ALREADY_EXISTS, "This bank login is already connected.");
        }
        users.recordConsent(userId, ConsentType.BANK_DATA_ACCESS, true, CONSENT_VERSION, null);
        audit.record(AuditAction.BANK_CONNECTED, userId, "financial_connection", c.getId(),
                Map.of("provider", p.id(), "institution", c.getInstitutionName()), ip);
        sync.sync(c.getId());
        return response(userId, c);
    }

    @Transactional(readOnly = true)
    public List<ConnectionResponse> list(UUID userId) {
        return connections.findLiveForOwner(userId).stream().map(c -> response(userId, c)).toList();
    }

    @Transactional
    public SyncResponse syncNow(UUID userId, UUID connectionId) {
        FinancialConnection c = requireLive(userId, connectionId);
        Instant last = c.getLastSyncAttemptAt();
        if (last != null && last.plus(props.manualSyncCooldown()).isAfter(clock.instant())) {
            throw new ApiException(ErrorCode.RATE_LIMITED, "This bank just synced. Try again in a minute.");
        }
        SyncResult r = sync.sync(c.getId());
        return new SyncResponse(r.added(), r.updated(), r.removed(), r.matched(), response(userId, c));
    }

    /** The user finished the provider's sign-in again (update mode). */
    @Transactional
    public ConnectionResponse reconnected(UUID userId, UUID connectionId, String ip) {
        FinancialConnection c = requireLive(userId, connectionId);
        BankDataProvider p = bank.provider();
        String token = bank.cipher().open(c.sealedToken(), c.getId());
        call(() -> {
            p.confirmReconnected(token);
            return null;
        });
        c.repaired();
        audit.record(AuditAction.BANK_RECONNECTED, userId, "financial_connection", c.getId(), Map.of(), ip);
        sync.sync(c.getId());
        return response(userId, c);
    }

    /**
     * Revokes access at the provider and forgets the token. Linked accounts become manual accounts that start
     * from the last balance the bank reported. {@code deleteImported}: also remove transactions that came from
     * the bank and archive those accounts (transactions the user entered themselves are kept).
     */
    @Transactional
    public void disconnect(UUID userId, UUID connectionId, boolean deleteImported, String ip) {
        FinancialConnection c = requireLive(userId, connectionId);
        revoke(c, AuditAction.BANK_DISCONNECTED, userId, ip, deleteImported);
    }

    /** Account deletion: revoke every connection at the provider (best effort), then the eraser removes rows. */
    @Transactional
    public void revokeAllForAccountDeletion(UUID userId) {
        for (FinancialConnection c : connections.findLiveForOwner(userId)) {
            revokeAtProvider(c);
            c.revoke(clock.instant());
        }
        connections.flush(); // before the eraser deletes the rows with plain SQL
    }

    /** The provider told us access was revoked (webhook). */
    @Transactional
    public void revokedByProvider(UUID connectionId) {
        connections.findById(connectionId).filter(FinancialConnection::isLive)
                .ifPresent(c -> revoke(c, AuditAction.BANK_ACCESS_REVOKED, c.getOwnerUserId(), null, false));
    }

    /** Development only: drive the mock bank from the UI and tests. */
    @Transactional
    public SyncResponse mockAction(UUID userId, UUID connectionId, String action) {
        if (!(bank.provider() instanceof MockBankDataProvider mock)) {
            throw ApiException.notFound();
        }
        FinancialConnection c = requireLive(userId, connectionId);
        String token = bank.cipher().open(c.sealedToken(), c.getId());
        switch (action) {
            case "new-activity" -> mock.simulateNewActivity(token);
            case "require-login" -> mock.requireLogin(token);
            default -> throw ApiException.notFound();
        }
        SyncResult r = sync.sync(c.getId());
        return new SyncResponse(r.added(), r.updated(), r.removed(), r.matched(), response(userId, c));
    }

    // ---- Internals ------------------------------------------------------------------------------

    private void revoke(FinancialConnection c, AuditAction action, UUID actor, String ip, boolean deleteImported) {
        revokeAtProvider(c);
        Instant now = clock.instant();
        c.revoke(now);
        List<FinancialAccount> linked = accountRepository.findByConnectionId(c.getId());
        if (deleteImported && !linked.isEmpty()) {
            List<UUID> ids = linked.stream().map(FinancialAccount::getId).toList();
            for (Transaction t : transactions.findActiveBySource(ids, TransactionSource.BANK_IMPORT)) {
                t.softDelete(now);
                events.publishEvent(new TransactionDeletedEvent(t.getOwnerUserId(), t.getId()));
            }
        }
        for (FinancialAccount a : linked) {
            a.unlink();
            if (deleteImported) {
                a.archive(now);
            }
        }
        if (connections.findLiveForOwner(c.getOwnerUserId()).stream().noneMatch(x -> !x.getId().equals(c.getId()))) {
            users.recordConsent(c.getOwnerUserId(), ConsentType.BANK_DATA_ACCESS, false, CONSENT_VERSION, null);
        }
        audit.record(action, actor, "financial_connection", c.getId(),
                Map.of("provider", c.getProvider(), "deletedImported", Boolean.toString(deleteImported)), ip);
    }

    private void revokeAtProvider(FinancialConnection c) {
        if (!bank.enabled() || !bank.provider().id().equals(c.getProvider())) {
            return;
        }
        try {
            bank.provider().remove(bank.cipher().open(c.sealedToken(), c.getId()));
        } catch (ProviderException e) {
            // We forget the token either way; the provider may already have dropped it.
            log.info("Provider removal for connection {} returned {}", c.getId(), e.code());
        }
    }

    private ConnectionResponse response(UUID userId, FinancialConnection c) {
        Map<UUID, BigDecimal> balances = accounts.balances(userId);
        List<AccountResponse> linked = accountRepository.findByConnectionId(c.getId()).stream()
                .map(a -> AccountResponse.from(a, balances.getOrDefault(a.getId(), a.getOpeningBalance())))
                .toList();
        boolean mock = "MOCK".equals(c.getProvider());
        return new ConnectionResponse(c.getId(), c.getInstitutionName(), c.getProvider(), mock, c.getStatus(),
                c.getLastSyncedAt(), c.getCreatedAt(), message(c), linked);
    }

    static String message(FinancialConnection c) {
        if (c.getStatus() == ConnectionStatus.NEEDS_REAUTH) {
            return c.getInstitutionName() + " needs you to sign in again. Until then, balances and transactions "
                    + "from this bank won’t update.";
        }
        if (c.getStatus() == ConnectionStatus.ERROR) {
            return switch (c.getLastErrorCode() == null ? "" : c.getLastErrorCode()) {
                case "REVOKED" -> "Access to " + c.getInstitutionName()
                        + " was removed at the bank. Disconnect it here and connect again to keep syncing.";
                case "RATE_LIMITED", "UNAVAILABLE" -> "We couldn’t reach " + c.getInstitutionName()
                        + " just now. We’ll try again automatically.";
                default -> "The last sync with " + c.getInstitutionName() + " didn’t finish. Try syncing again.";
            };
        }
        if (c.isAwaitingFirstTransactions()) {
            return c.getInstitutionName() + " is still sending your transactions. They usually appear within a few minutes.";
        }
        return null;
    }

    private User requireVerified(UUID userId) {
        User user = users.requireActive(userId);
        if (!user.isEmailVerified()) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "Please confirm your email address before connecting a bank.");
        }
        return user;
    }

    private FinancialConnection requireLive(UUID userId, UUID connectionId) {
        return connections.findByIdAndOwnerUserId(connectionId, userId).filter(FinancialConnection::isLive)
                .orElseThrow(ApiException::notFound);
    }

    private interface ProviderCall<T> {
        T run();
    }

    /** Translates provider failures into calm API errors. */
    private static <T> T call(ProviderCall<T> body) {
        try {
            return body.run();
        } catch (ProviderException e) {
            throw switch (e.code()) {
                case RATE_LIMITED -> new ApiException(ErrorCode.RATE_LIMITED,
                        "Your bank connection service is busy. Please try again in a minute.");
                case UNAVAILABLE -> new ApiException(ErrorCode.PROVIDER_UNAVAILABLE);
                case INVALID_REQUEST -> new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "That bank sign-in didn’t complete. Please try connecting again.");
                case LOGIN_REQUIRED, REVOKED -> new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                        "Your bank needs you to sign in again.");
                default -> new ApiException(ErrorCode.PROVIDER_UNAVAILABLE);
            };
        }
    }
}
