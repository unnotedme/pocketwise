package com.pocketwise.bank.dto;

import com.pocketwise.account.dto.AccountResponse;
import com.pocketwise.bank.entity.ConnectionStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BankDtos {

    private BankDtos() {}

    /** {@code mock}: development data, never a real bank. {@code available} false: bank linking is turned off. */
    public record BankStatusResponse(boolean available, String provider, String providerLabel, boolean mock,
            boolean emailVerified, int connectionCount, int maxConnections) {}

    /** {@code connectionId}: repair an existing connection (the provider's update mode). */
    public record LinkTokenRequest(UUID connectionId) {}

    public record LinkTokenResponse(String linkToken, Instant expiresAt, String provider, boolean mock) {}

    /** {@code consent} must be true: the user agreed to share read-only account data. */
    public record ConnectRequest(
            @NotBlank @Size(max = 500) String publicToken,
            @AssertTrue(message = "Please agree to share your account data to connect a bank") boolean consent) {}

    /**
     * {@code message}: a calm, user-facing explanation when something needs attention. Tokens and provider
     * item ids are never included.
     */
    public record ConnectionResponse(UUID id, String institutionName, String provider, boolean mock,
            ConnectionStatus status, Instant lastSyncedAt, Instant connectedAt, String message,
            List<AccountResponse> accounts) {}

    public record SyncResponse(int added, int updated, int removed, int matched, ConnectionResponse connection) {}
}
