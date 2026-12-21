package com.pocketwise.bank.provider.mock;

import com.pocketwise.account.entity.AccountType;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.provider.ProviderException;
import com.pocketwise.bank.provider.ProviderModels.CategoryHint;
import com.pocketwise.bank.provider.ProviderModels.ExchangedItem;
import com.pocketwise.bank.provider.ProviderModels.LinkToken;
import com.pocketwise.bank.provider.ProviderModels.ProviderAccount;
import com.pocketwise.bank.provider.ProviderModels.ProviderTransaction;
import com.pocketwise.bank.provider.ProviderModels.SyncPage;
import com.pocketwise.bank.provider.ProviderModels.WebhookNotice;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DEVELOPMENT MOCK. Generates fake, clearly labelled bank data so the whole connect → sync → reconnect →
 * disconnect flow can be built and tested without provider credentials. Never enabled in production
 * (see {@code BankProviderConfig}). State is in memory; after a restart an item's history is regenerated
 * from its id, so cursors stay valid but simulated new activity is lost.
 */
public class MockBankDataProvider implements BankDataProvider {

    public static final String INSTITUTION = "Development Mock Bank";
    static final String CHEQUING = "mock-acct-chequing";
    static final String VISA = "mock-acct-visa";
    private static final int PAGE_SIZE = 25;
    private static final BigDecimal CHEQUING_START = new BigDecimal("1500.00");

    private final Clock clock;
    private final ZoneId zone = ZoneId.of("America/Halifax");
    private final Map<String, Item> items = new ConcurrentHashMap<>();

    public MockBankDataProvider(Clock clock) {
        this.clock = clock;
    }

    @Override
    public String id() {
        return "MOCK";
    }

    @Override
    public String label() {
        return INSTITUTION;
    }

    @Override
    public boolean isMock() {
        return true;
    }

    @Override
    public LinkToken createLinkToken(UUID userId, String accessToken) {
        if (accessToken != null) {
            item(accessToken); // validates
        }
        return new LinkToken("mock-link-" + UUID.randomUUID(), clock.instant().plusSeconds(1800));
    }

    @Override
    public ExchangedItem exchange(String publicToken) {
        if (publicToken == null || !publicToken.startsWith("mock-public-")) {
            throw new ProviderException(ProviderException.Code.INVALID_REQUEST, "Unknown mock public token");
        }
        String itemId = "mock-item-" + UUID.randomUUID();
        items.put(itemId, new Item(itemId, today()));
        return new ExchangedItem("mock-access-" + itemId, itemId, INSTITUTION);
    }

    @Override
    public List<ProviderAccount> accounts(String accessToken) {
        Item item = item(accessToken);
        synchronized (item) {
            item.check();
            return item.accounts();
        }
    }

    @Override
    public SyncPage sync(String accessToken, String cursor) {
        Item item = item(accessToken);
        synchronized (item) {
            item.check();
            int from = cursor == null || cursor.isBlank() ? 0 : Integer.parseInt(cursor);
            int to = Math.min(item.log.size(), from + PAGE_SIZE);
            List<ProviderTransaction> added = new ArrayList<>();
            List<ProviderTransaction> modified = new ArrayList<>();
            List<String> removed = new ArrayList<>();
            for (Event e : item.log.subList(from, to)) {
                switch (e.kind) {
                    case ADDED -> added.add(e.tx);
                    case MODIFIED -> modified.add(e.tx);
                    case REMOVED -> removed.add(e.removedId);
                }
            }
            return new SyncPage(added, modified, removed, Integer.toString(to), to < item.log.size(), item.accounts());
        }
    }

    @Override
    public void remove(String accessToken) {
        Item item = item(accessToken);
        synchronized (item) {
            item.revoked = true;
        }
    }

    @Override
    public void confirmReconnected(String accessToken) {
        Item item = item(accessToken);
        synchronized (item) {
            item.loginRequired = false;
        }
    }

    @Override
    public Optional<WebhookNotice> parseWebhook(String rawBody, Map<String, String> headers) {
        return Optional.empty();
    }

    // ---- Development controls -----------------------------------------------------------------------

    /** Posts every pending transaction (one with a tip added) and adds two new pending purchases. */
    public void simulateNewActivity(String accessToken) {
        Item item = item(accessToken);
        synchronized (item) {
            LocalDate today = today();
            for (ProviderTransaction p : List.copyOf(item.pending)) {
                BigDecimal amount = p.category() == CategoryHint.DINING
                        ? p.amount().multiply(new BigDecimal("1.15")).setScale(2, RoundingMode.HALF_UP)
                        : p.amount();
                ProviderTransaction posted = new ProviderTransaction("mock-tx-" + (++item.seq), p.providerAccountId(),
                        amount, p.outflow(), p.currency(), p.date(), p.description(), false,
                        p.providerTransactionId(), p.category());
                item.log.add(Event.removed(p.providerTransactionId()));
                item.log.add(Event.added(posted));
                item.posted.add(posted);
            }
            item.pending.clear();
            item.addPending(VISA, "Corner Bistro", "38.40", today, CategoryHint.DINING);
            item.addPending(CHEQUING, "FreshMart Groceries", "64.12", today, CategoryHint.GROCERIES);
        }
    }

    /** The bank now asks the user to sign in again; syncs fail until they reconnect. */
    public void requireLogin(String accessToken) {
        Item item = item(accessToken);
        synchronized (item) {
            item.loginRequired = true;
        }
    }

    // ---- Internals ------------------------------------------------------------------------------

    private LocalDate today() {
        return LocalDate.now(clock.withZone(zone));
    }

    private Item item(String accessToken) {
        if (accessToken == null || !accessToken.startsWith("mock-access-")) {
            throw new ProviderException(ProviderException.Code.INVALID_REQUEST, "Unknown mock access token");
        }
        String itemId = accessToken.substring("mock-access-".length());
        return items.computeIfAbsent(itemId, id -> new Item(id, today()));
    }

    private enum Kind { ADDED, MODIFIED, REMOVED }

    private record Event(Kind kind, ProviderTransaction tx, String removedId) {
        static Event added(ProviderTransaction tx) {
            return new Event(Kind.ADDED, tx, null);
        }

        static Event removed(String id) {
            return new Event(Kind.REMOVED, null, id);
        }
    }

    private static final class Item {
        final List<Event> log = new ArrayList<>();
        final List<ProviderTransaction> posted = new ArrayList<>();
        final List<ProviderTransaction> pending = new ArrayList<>();
        int seq;
        boolean loginRequired;
        boolean revoked;

        Item(String itemId, LocalDate today) {
            Random r = new Random(itemId.hashCode());
            String[][] visaShops = {{"Corner Bistro", "DINING"}, {"StreamFlix", "SUBSCRIPTIONS"},
                {"Maple Books", "SHOPPING"}, {"City Transit", "TRANSPORTATION"}, {"Bean There Café", "DINING"}};
            for (int daysAgo = 45; daysAgo >= 2; daysAgo--) {
                LocalDate d = today.minusDays(daysAgo);
                if (daysAgo % 14 == 3) {
                    post(CHEQUING, "Payroll deposit ACME Corp", "2000.00", false, d, CategoryHint.SALARY);
                }
                if (d.getDayOfMonth() == 1) {
                    post(CHEQUING, "Rent payment", "1400.00", true, d, CategoryHint.HOUSING);
                    post(CHEQUING, "Visa payment - thank you", "250.00", true, d, CategoryHint.TRANSFER);
                }
                if (daysAgo % 7 == 5) {
                    post(CHEQUING, "FreshMart Groceries", cents(r, 45, 140), true, d, CategoryHint.GROCERIES);
                }
                if (daysAgo % 3 == 0) {
                    String[] shop = visaShops[r.nextInt(visaShops.length)];
                    post(VISA, shop[0], cents(r, 4, 60), true, d, CategoryHint.valueOf(shop[1]));
                }
            }
            addPending(VISA, "Bean There Café", "6.25", today.minusDays(1), CategoryHint.DINING);
            addPending(CHEQUING, "Gas Station 24", "52.00", today, CategoryHint.TRANSPORTATION);
        }

        void post(String account, String name, String amount, boolean outflow, LocalDate date, CategoryHint hint) {
            ProviderTransaction tx = new ProviderTransaction("mock-tx-" + (++seq), account, new BigDecimal(amount),
                    outflow, "CAD", date, name, false, null, hint);
            posted.add(tx);
            log.add(Event.added(tx));
        }

        void addPending(String account, String name, String amount, LocalDate date, CategoryHint hint) {
            ProviderTransaction tx = new ProviderTransaction("mock-pending-" + (++seq), account, new BigDecimal(amount),
                    true, "CAD", date, name, true, null, hint);
            pending.add(tx);
            log.add(Event.added(tx));
        }

        void check() {
            if (revoked) {
                throw new ProviderException(ProviderException.Code.REVOKED, "Access to this mock item was removed");
            }
            if (loginRequired) {
                throw new ProviderException(ProviderException.Code.LOGIN_REQUIRED, "The mock bank wants you to sign in again");
            }
        }

        List<ProviderAccount> accounts() {
            BigDecimal chequing = CHEQUING_START;
            BigDecimal visa = BigDecimal.ZERO.setScale(2);
            for (ProviderTransaction t : posted) {
                BigDecimal signed = t.outflow() ? t.amount().negate() : t.amount();
                if (t.providerAccountId().equals(CHEQUING)) {
                    chequing = chequing.add(signed);
                    if ("Visa payment - thank you".equals(t.description())) {
                        visa = visa.add(t.amount());
                    }
                } else {
                    visa = visa.add(signed);
                }
            }
            BigDecimal pendingOut = pending.stream().filter(p -> p.providerAccountId().equals(CHEQUING))
                    .map(ProviderTransaction::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            return List.of(
                    new ProviderAccount(CHEQUING, "Mock Chequing", AccountType.CHEQUING, "CAD", "0001", chequing,
                            chequing.subtract(pendingOut)),
                    new ProviderAccount(VISA, "Mock Visa", AccountType.CREDIT_CARD, "CAD", "0002", visa, null));
        }

        private static String cents(Random r, int min, int max) {
            return BigDecimal.valueOf(min * 100L + r.nextInt((max - min) * 100)).movePointLeft(2).toPlainString();
        }
    }
}
