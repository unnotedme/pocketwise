package com.pocketwise.bank.crypto;

import java.util.UUID;

/**
 * Encrypts provider access tokens at rest. The connection id is bound as associated data, so a token
 * copied onto another connection's row fails to decrypt. Implementations never log plaintext.
 */
public interface TokenCipher {

    Sealed seal(String plaintext, UUID connectionId);

    String open(Sealed sealed, UUID connectionId);

    record Sealed(String keyId, byte[] ciphertext) {}
}
