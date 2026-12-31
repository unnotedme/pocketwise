package com.pocketwise.bank.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/** Startup refuses unsafe combinations rather than running half-configured. */
class BankProviderConfigTest {

    static final String KEY = "ZGV2LW9ubHktYmFuay10b2tlbi1rZXktMzJieXRlcyE=";

    static BankProperties props(String provider, String cipher, String plaidEnv) {
        return new BankProperties(provider, cipher, "k1", Map.of("k1", KEY), null, false, null, null, 0,
                new BankProperties.Plaid("id", "secret", plaidEnv, null, null, null, null));
    }

    static MockEnvironment env(String... profiles) {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles(profiles);
        return env;
    }

    @Test
    void offByDefault() {
        BankProperties none = props(null, null, null);
        assertThat(none.enabled()).isFalse();
        assertThat(BankProviderConfig.provider(none, env(), Clock.systemUTC(), RestClient.builder(),
                JsonMapper.builder().build())).isEmpty();
        assertThat(BankProviderConfig.cipher(none)).isEmpty();
    }

    @Test
    void theMockBankNeverRunsInProduction() {
        assertThatThrownBy(() -> BankProviderConfig.provider(props("mock", "local", null), env("prod"),
                Clock.systemUTC(), RestClient.builder(), JsonMapper.builder().build()))
                .hasMessageContaining("prod");
        assertThat(BankProviderConfig.provider(props("mock", "local", null), env("dev"), Clock.systemUTC(),
                RestClient.builder(), JsonMapper.builder().build())).isPresent();
    }

    @Test
    void plaidProductionNeedsManagedKeys() {
        assertThatThrownBy(() -> BankProviderConfig.provider(props("plaid", "local", "production"), env("prod"),
                Clock.systemUTC(), RestClient.builder(), JsonMapper.builder().build()))
                .hasMessageContaining("kms");
        assertThatThrownBy(() -> BankProviderConfig.cipher(props("plaid", "kms", "production")))
                .hasMessageContaining("POCKETWISE_BANK_KMS_KEY_ID");
        assertThat(BankProviderConfig.provider(props("plaid", "local", "sandbox"), env(), Clock.systemUTC(),
                RestClient.builder(), JsonMapper.builder().build())).isPresent();
    }

    @Test
    void secretsNeverAppearInToString() {
        String s = props("plaid", "local", "sandbox").toString();
        assertThat(s).doesNotContain(KEY).doesNotContain("secret=secret");
    }
}
