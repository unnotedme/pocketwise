package com.pocketwise.bank.config;

import com.pocketwise.bank.crypto.TokenCipher;
import com.pocketwise.bank.provider.BankDataProvider;
import com.pocketwise.common.error.ApiException;
import com.pocketwise.common.error.ErrorCode;

/** The configured provider and cipher, or neither when bank linking is turned off. */
public final class BankIntegration {

    private final BankDataProvider provider;
    private final TokenCipher cipher;

    public BankIntegration(BankDataProvider provider, TokenCipher cipher) {
        this.provider = provider;
        this.cipher = cipher;
    }

    public boolean enabled() {
        return provider != null;
    }

    public BankDataProvider provider() {
        if (provider == null) {
            throw new ApiException(ErrorCode.BUSINESS_RULE_VIOLATION,
                    "Bank connections aren't available on this server. You can keep tracking accounts by hand.");
        }
        return provider;
    }

    public TokenCipher cipher() {
        if (cipher == null) {
            throw new IllegalStateException("Bank token cipher isn't configured");
        }
        return cipher;
    }
}
