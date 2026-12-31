package com.pocketwise.bank.config;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Bank connectivity settings ({@code pocketwise.bank.*}). {@code provider}: {@code none} (bank linking off),
 * {@code mock} (development only) or {@code plaid}. Token keys are base64 AES-256 keys by key id; the active
 * key encrypts, any listed key decrypts (rotation). {@code kmsKeyId}: the AWS KMS key used when {@code cipher=kms}.
 */
@ConfigurationProperties(prefix = "pocketwise.bank")
public record BankProperties(
        String provider,
        String cipher,
        String activeKeyId,
        Map<String, String> tokenKeys,
        String kmsKeyId,
        boolean scheduledSyncEnabled,
        Duration scheduledSyncInterval,
        Duration manualSyncCooldown,
        int maxConnectionsPerUser,
        Plaid plaid) {

    public BankProperties {
        provider = provider == null || provider.isBlank() ? "none" : provider.strip().toLowerCase();
        cipher = cipher == null || cipher.isBlank() ? "local" : cipher.strip().toLowerCase();
        tokenKeys = tokenKeys == null ? Map.of() : Map.copyOf(tokenKeys);
        scheduledSyncInterval = scheduledSyncInterval == null ? Duration.ofHours(6) : scheduledSyncInterval;
        manualSyncCooldown = manualSyncCooldown == null ? Duration.ofMinutes(1) : manualSyncCooldown;
        maxConnectionsPerUser = maxConnectionsPerUser <= 0 ? 10 : maxConnectionsPerUser;
        plaid = plaid == null ? new Plaid(null, null, null, null, null, null, null) : plaid;
    }

    public boolean enabled() {
        return !"none".equals(provider);
    }

    /** {@code environment}: sandbox or production. Credentials come from the environment only. */
    public record Plaid(String clientId, String secret, String environment, String webhookUrl, String clientName,
            List<String> countryCodes, String redirectUri) {

        public Plaid {
            environment = environment == null || environment.isBlank() ? "sandbox" : environment.strip().toLowerCase();
            clientName = clientName == null || clientName.isBlank() ? "Pocketwise" : clientName;
            countryCodes = countryCodes == null || countryCodes.isEmpty() ? List.of("CA") : List.copyOf(countryCodes);
        }

        public String baseUrl() {
            return "production".equals(environment) ? "https://production.plaid.com" : "https://sandbox.plaid.com";
        }

        @Override
        public String toString() {
            return "Plaid[environment=" + environment + ", clientId=" + (clientId == null ? "unset" : "set") + "]";
        }
    }

    @Override
    public String toString() {
        // Never print keys or secrets.
        return "BankProperties[provider=" + provider + ", cipher=" + cipher + ", activeKeyId=" + activeKeyId
                + ", keys=" + tokenKeys.keySet() + ", plaid=" + plaid + "]";
    }
}
