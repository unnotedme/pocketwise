package com.pocketwise.bank.config;

import com.pocketwise.bank.crypto.LocalAesGcmTokenCipher;
import com.pocketwise.bank.crypto.TokenCipher;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.bank.provider.mock.MockBankDataProvider;
import com.pocketwise.bank.provider.plaid.PlaidBankDataProvider;
import com.pocketwise.bank.provider.plaid.PlaidWebhookVerifier;
import java.time.Clock;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.ObjectMapper;

/**
 * Chooses the bank provider and token cipher, failing fast on unsafe combinations instead of silently
 * falling back: the mock is refused under the {@code prod} profile, and Plaid's production environment is
 * refused until a KMS-backed cipher exists.
 */
@Configuration
public class BankProviderConfig {

    @Bean
    BankIntegration bankIntegration(BankProperties props, Environment env, Clock clock,
            ObjectProvider<RestClient.Builder> httpBuilder, ObjectMapper json) {
        RestClient.Builder http = httpBuilder.getIfAvailable(RestClient::builder);
        return new BankIntegration(provider(props, env, clock, http, json).orElse(null), cipher(props).orElse(null));
    }

    static Optional<BankDataProvider> provider(BankProperties props, Environment env, Clock clock,
            RestClient.Builder http, ObjectMapper json) {
        boolean prod = Arrays.asList(env.getActiveProfiles()).contains("prod");
        return switch (props.provider()) {
            case "none" -> Optional.empty();
            case "mock" -> {
                if (prod) {
                    throw new IllegalStateException("The mock bank provider can't run with the prod profile");
                }
                yield Optional.of(new MockBankDataProvider(clock));
            }
            case "plaid" -> {
                if ("production".equals(props.plaid().environment()) && !"kms".equals(props.cipher())) {
                    throw new IllegalStateException(
                            "Plaid production requires pocketwise.bank.cipher=kms (not implemented yet)");
                }
                yield Optional.of(new PlaidBankDataProvider(props.plaid(), http, json, new PlaidWebhookVerifier(clock)));
            }
            default -> throw new IllegalStateException("Unknown pocketwise.bank.provider: " + props.provider());
        };
    }

    static Optional<TokenCipher> cipher(BankProperties props) {
        if (!props.enabled()) {
            return Optional.empty();
        }
        return switch (props.cipher()) {
            case "local" -> Optional.of(new LocalAesGcmTokenCipher(props.tokenKeys(), props.activeKeyId()));
            case "kms" -> throw new IllegalStateException(
                    "pocketwise.bank.cipher=kms isn't implemented yet; it arrives with the production infrastructure");
            default -> throw new IllegalStateException("Unknown pocketwise.bank.cipher: " + props.cipher());
        };
    }
}
