package com.pocketwise.bank.provider;

import com.pocketwise.account.entity.AccountType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Provider-neutral shapes. Amounts are BigDecimal; never floats. */
public final class ProviderModels {

    private ProviderModels() {}

    public record LinkToken(String token, Instant expiresAt) {}

    /** {@code accessToken} is secret: encrypt it immediately and never log it. */
    public record ExchangedItem(String accessToken, String itemId, String institutionName) {
        @Override
        public String toString() {
            return "ExchangedItem[itemId=" + itemId + ", institution=" + institutionName + "]";
        }
    }

    /**
     * {@code currentBalance} uses our sign convention: money owed on a credit card or loan is negative.
     * {@code mask}: last digits as the provider reports them (we keep it only if it is exactly 4 digits).
     */
    public record ProviderAccount(String providerAccountId, String name, AccountType type, String currency,
            String mask, BigDecimal currentBalance, BigDecimal availableBalance) {}

    /**
     * {@code amount} is positive; {@code outflow} says which way the money went. {@code pendingTransactionId}:
     * for a posted transaction, the id of the pending one it replaces (if the provider knows it).
     */
    public record ProviderTransaction(String providerTransactionId, String providerAccountId, BigDecimal amount,
            boolean outflow, String currency, LocalDate date, String description, boolean pending,
            String pendingTransactionId, CategoryHint category) {}

    public record SyncPage(List<ProviderTransaction> added, List<ProviderTransaction> modified, List<String> removed,
            String nextCursor, boolean hasMore, List<ProviderAccount> accounts) {}

    /** What a webhook asks us to do. */
    public record WebhookNotice(String eventType, String itemId, Action action) {
        public enum Action { SYNC, NEEDS_REAUTH, REPAIRED, REVOKED, IGNORE }
    }

    /** Provider category, translated to one of our default categories by {@code BankCategoryMapper}. */
    public enum CategoryHint {
        HOUSING, UTILITIES, GROCERIES, DINING, TRANSPORTATION, PHONE_INTERNET, INSURANCE, HEALTH, SUBSCRIPTIONS,
        SHOPPING, ENTERTAINMENT, CHILDCARE, DEBT_PAYMENT, GIFTS, SALARY, GOVERNMENT, REFUND, OTHER_INCOME, TRANSFER,
        OTHER
    }
}
