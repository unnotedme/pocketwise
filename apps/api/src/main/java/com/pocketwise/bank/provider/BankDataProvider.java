package com.pocketwise.bank.provider;

import com.pocketwise.bank.provider.ProviderModels.ExchangedItem;
import com.pocketwise.bank.provider.ProviderModels.LinkToken;
import com.pocketwise.bank.provider.ProviderModels.ProviderAccount;
import com.pocketwise.bank.provider.ProviderModels.SyncPage;
import com.pocketwise.bank.provider.ProviderModels.WebhookNotice;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Port to a bank-data aggregator. Access tokens pass through here in plaintext only in memory; callers
 * encrypt them before storage and never return them to clients. Implementations throw
 * {@link ProviderException} with a provider-neutral code.
 */
public interface BankDataProvider {

    /** Stored in {@code financial_connections.provider}. */
    String id();

    /** Shown to users, e.g. "Plaid" or "Development mock bank". */
    String label();

    boolean isMock();

    /** Starts the provider's own sign-in UI. {@code accessToken} non-null: update mode, to repair a connection. */
    LinkToken createLinkToken(UUID userId, String accessToken);

    /** Exchanges the one-time public token from the provider UI for a long-lived access token. */
    ExchangedItem exchange(String publicToken);

    List<ProviderAccount> accounts(String accessToken);

    /** One page of changes since {@code cursor} (null = from the start). */
    SyncPage sync(String accessToken, String cursor);

    /** Revokes the access token at the provider. */
    void remove(String accessToken);

    /** Called after the user finished the provider's update-mode sign-in. Most providers need nothing here. */
    default void confirmReconnected(String accessToken) {}

    /** Verifies and parses a webhook. Empty when this provider doesn't use webhooks. Throws on a bad signature. */
    Optional<WebhookNotice> parseWebhook(String rawBody, Map<String, String> headers);
}
